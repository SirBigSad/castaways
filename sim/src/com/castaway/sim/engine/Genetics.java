package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Inheritance and inbreeding (v1.6 generations).
 *
 * <p>Children inherit from their parents, through the existing birth path:
 * {@link Generations#daily(Sim)} picks up every newborn the day after it is
 * born (see {@link #processNewborns(Sim)}) and applies this class.
 *
 * <ul>
 *   <li><b>Temperament.</b> Each Big Five trait of the child is the
 *       mid-parent average plus a little noise (±6). With only one known
 *       parent (Hannah's baby: the father is unknown, {@code fatherId ==
 *       -1}) the other half is the population mean (50) and the noise is
 *       wider (±10) — regression to the mean, honestly applied.</li>
 *   <li><b>Physical predispositions.</b> Eyesight (the existing
 *       {@code needsGlasses} flag, which the age caps already read),
 *       build (a sturdy/slight axis that moves immune strength a little),
 *       and a diabetes risk (0..1) carried as a risk factor, not a
 *       sentence: a high-risk adult has a small daily chance of
 *       developing diabetes, and the existing no-metformin mechanics
 *       then do what they do.</li>
 *   <li><b>Inbreeding.</b> The colony grows from ten founders, so every
 *       conception between two island-born people can be between
 *       relatives. {@link #coefficientOfInbreeding(Sim, Person, Person)}
 *       is the standard path-counting coefficient (Wright's F), summed
 *       over common ancestors up to great-great-grandparents:
 *       siblings 0.25, parent–child 0.25, uncle–niece 0.125,
 *       half-siblings 0.125, first cousins 0.0625, unrelated 0. The
 *       consequences are real and measurable, not a lecture: a lower
 *       immune strength at birth (F × 40), a daily infant-mortality
 *       hazard while under one year old (F × 0.002/day — about 17% over
 *       the first year at F = 0.25, zero for outbred babies), and a
 *       "born frail" note at F ≥ 0.25.</li>
 * </ul>
 *
 * <p>State (counts and per-person values) lives here and persists through
 * {@link Generations}; nothing here touches the save version. All
 * randomness flows through {@code sim.generationsRng}.
 */
public final class Genetics {

    /** Inbred at or above this coefficient (first cousins, 0.0625). */
    public static final double INBRED_THRESHOLD = 0.0625;
    /** Daily infant-mortality hazard per unit of F, while under one year. */
    public static final double INFANT_HAZARD_PER_F = 0.002;
    /** Immune-strength penalty at birth per unit of F. */
    public static final double BIRTH_IMMUNE_PENALTY_PER_F = 40;
    /** Daily chance of adult-onset diabetes per unit of risk (adults
     *  30+ with risk ≥ 0.6 only — about 0.5%/year at the top of the
     *  range, a risk factor, not a sentence). */
    public static final double DIABETES_ONSET_PER_DAY = 0.00002;

    // ------------------------------------------------------------ state

    /** F recorded at birth, by baby id. */
    final Map<Integer, Double> birthF = new HashMap<>();
    /** Diabetes risk 0..1, by person id (island-born only; founders
     *  read their flag instead). */
    final Map<Integer, Double> diabetesRisk = new HashMap<>();
    /** Build −1 (slight) .. +1 (sturdy), by person id. */
    final Map<Integer, Double> build = new HashMap<>();
    /** Babies already processed by {@link #processNewborns(Sim)}. */
    final Set<Integer> processedBabies = new HashSet<>();
    /** Infant deaths before age one already counted (so a death is
     *  counted once, however many daily passes see it). */
    final Set<Integer> infantDeathsCounted = new HashSet<>();

    /** Births recorded (any F). */
    public int birthsRecorded;
    /** Births at F ≥ {@link #INBRED_THRESHOLD}. */
    public int inbredBirths;
    /** Infant deaths (before age one) among inbred babies. */
    public int infantDeathsInbred;
    /** Infant deaths (before age one) among outbred babies. */
    public int infantDeathsOutbred;
    /** Adults who developed diabetes from an inherited risk. */
    public int diabetesOnsets;

    // ------------------------------------------------------------ pedigree

    /**
     * Ancestors of a person, as ancestor id → distances in generations.
     * The person themself is in the map at distance 0 (that is what makes
     * parent–child mating count: the parent is a "common ancestor" of the
     * two parents at distances 0 and 1). A person can appear at several
     * distances through different lines; all of them count.
     */
    static Map<Integer, List<Integer>> ancestors(Sim sim, Person p, int maxDepth) {
        Map<Integer, List<Integer>> out = new HashMap<>();
        // BFS over (person, distance) pairs; a person reached at a new
        // distance is a new path and counts separately.
        List<int[]> frontier = new ArrayList<>();
        frontier.add(new int[]{p.id, 0});
        Set<String> seen = new HashSet<>();
        seen.add(p.id + ":0");
        while (!frontier.isEmpty()) {
            List<int[]> next = new ArrayList<>();
            for (int[] step : frontier) {
                int id = step[0];
                int d = step[1];
                out.computeIfAbsent(id, k -> new ArrayList<>()).add(d);
                if (d >= maxDepth) continue;
                Person cur = sim.getPerson(id);
                if (cur == null) continue;
                for (int parentId : new int[]{cur.motherId, cur.fatherId}) {
                    if (parentId < 0) continue;
                    String key = parentId + ":" + (d + 1);
                    if (seen.add(key)) next.add(new int[]{parentId, d + 1});
                }
            }
            frontier = next;
        }
        return out;
    }

    /**
     * Wright's coefficient of inbreeding for a child of these two parents:
     * the sum over every common ancestor A of (1/2)^(n1+n2+1) × (1 + F_A),
     * where n1/n2 are the generations from each parent to A and F_A is
     * A's own coefficient. Unknown parent → 0 (an unrelated outsider).
     * Pedigrees on this island are shallow (founders have no recorded
     * parents), so depth 4 covers every real line.
     */
    public static double coefficientOfInbreeding(Sim sim, Person mother, Person father) {
        if (mother == null || father == null) return 0;
        Map<Integer, List<Integer>> mAnc = ancestors(sim, mother, 4);
        Map<Integer, List<Integer>> fAnc = ancestors(sim, father, 4);
        double f = 0;
        for (Map.Entry<Integer, List<Integer>> e : mAnc.entrySet()) {
            List<Integer> fDist = fAnc.get(e.getKey());
            if (fDist == null) continue;
            double fAncestor = coefficientOfPerson(sim, sim.getPerson(e.getKey()), 3);
            for (int n1 : e.getValue()) {
                for (int n2 : fDist) {
                    f += Math.pow(0.5, n1 + n2 + 1) * (1 + fAncestor);
                }
            }
        }
        return Math.min(0.5, f);
    }

    /** F of one person (the coefficient for a child of their parents). */
    static double coefficientOfPerson(Sim sim, Person p, int depthLeft) {
        if (p == null || depthLeft <= 0) return 0;
        Person mother = p.motherId < 0 ? null : sim.getPerson(p.motherId);
        Person father = p.fatherId < 0 ? null : sim.getPerson(p.fatherId);
        if (mother == null || father == null) return 0;
        // Same sum as the pair version, but one level shallower so the
        // recursion always terminates on a founder (no parents recorded).
        Map<Integer, List<Integer>> mAnc = ancestors(sim, mother, 3);
        Map<Integer, List<Integer>> fAnc = ancestors(sim, father, 3);
        double f = 0;
        for (Map.Entry<Integer, List<Integer>> e : mAnc.entrySet()) {
            List<Integer> fDist = fAnc.get(e.getKey());
            if (fDist == null) continue;
            double fAncestor = coefficientOfPerson(sim, sim.getPerson(e.getKey()), depthLeft - 1);
            for (int n1 : e.getValue()) {
                for (int n2 : fDist) {
                    f += Math.pow(0.5, n1 + n2 + 1) * (1 + fAncestor);
                }
            }
        }
        return Math.min(0.5, f);
    }

    /** The daily infant-mortality hazard for a baby with this F. */
    public static double infantHazardPerDay(double f) {
        return f <= 0 ? 0 : f * INFANT_HAZARD_PER_F;
    }

    // ------------------------------------------------------------ birth

    /**
     * Apply inheritance to a newborn. Called once per baby, from
     * {@link #processNewborns(Sim)} on the daily pass after the birth
     * (the birth itself is {@code Sim.resolveBirth}; this class only
     * reads the parents through {@code motherId}/{@code fatherId}).
     */
    static void applyAtBirth(Sim sim, Genetics g, Person baby, Person mother, Person father) {
        double f = coefficientOfInbreeding(sim, mother, father);
        g.birthF.put(baby.id, f);
        g.birthsRecorded++;
        if (f >= INBRED_THRESHOLD) g.inbredBirths++;
        Mind m = baby.mind;
        double noise = father == null ? 10 : 6;
        m.openness = inherit(sim, mother == null ? 50 : mother.mind.openness,
                father == null ? 50 : father.mind.openness, noise);
        m.conscientiousness = inherit(sim,
                mother == null ? 50 : mother.mind.conscientiousness,
                father == null ? 50 : father.mind.conscientiousness, noise);
        m.extraversion = inherit(sim,
                mother == null ? 50 : mother.mind.extraversion,
                father == null ? 50 : father.mind.extraversion, noise);
        m.agreeableness = inherit(sim,
                mother == null ? 50 : mother.mind.agreeableness,
                father == null ? 50 : father.mind.agreeableness, noise);
        m.neuroticism = inherit(sim,
                mother == null ? 50 : mother.mind.neuroticism,
                father == null ? 50 : father.mind.neuroticism, noise);
        // Eyesight: a tendency, not a fate. Base 5%, +15 points per
        // parent who needs glasses.
        double glassesChance = 0.05
                + (mother != null && mother.needsGlasses ? 0.15 : 0)
                + (father != null && father.needsGlasses ? 0.15 : 0);
        if (sim.generationsRng.chance(glassesChance)) baby.needsGlasses = true;
        // Diabetes risk: a diabetic parent counts 0.85, anyone else
        // their stored risk (founders default 0.10). Averaged, with noise.
        double motherRisk = mother == null ? 0.10
                : (mother.diabetic ? 0.85 : g.diabetesRisk.getOrDefault(mother.id, 0.10));
        double fatherRisk = father == null ? 0.10
                : (father.diabetic ? 0.85 : g.diabetesRisk.getOrDefault(father.id, 0.10));
        double risk = Math.min(1, Math.max(0, 0.5 * (motherRisk + fatherRisk) + sim.generationsRng.range(-0.08, 0.08)));
        g.diabetesRisk.put(baby.id, risk);
        // Build: mid-parent, with noise; sturdy children start a little
        // hardier, slight ones a little less so.
        double motherBuild = mother == null ? 0 : g.build.getOrDefault(mother.id, 0.0);
        double fatherBuild = father == null ? 0 : g.build.getOrDefault(father.id, 0.0);
        double b = Math.min(1, Math.max(-1, 0.5 * (motherBuild + fatherBuild) + sim.generationsRng.range(-0.2, 0.2)));
        g.build.put(baby.id, b);
        baby.body.immuneStrength = Body.clamp(baby.body.immuneStrength + b * 5 - f * BIRTH_IMMUNE_PENALTY_PER_F, 20, 100);
        if (f >= 0.25) {
            baby.notes = baby.notes + " Born frail.";
        }
    }

    /** Mid-parent average plus noise, clamped 0..100. */
    private static double inherit(Sim sim, double motherTrait, double fatherTrait, double noise) {
        double mid = 0.5 * (motherTrait + fatherTrait);
        return Mind.clamp(mid + sim.generationsRng.range(-noise, noise));
    }

    /** Pick up every island-born baby that has not had inheritance
     *  applied yet. The father comes from the mother's
     *  {@code conceptionFatherId} (set at conception in
     *  {@code Fertility.maybeConceive}; −1 for Hannah's scripted
     *  pregnancy, whose father is unknown). */
    static void processNewborns(Sim sim) {
        Genetics g = sim.generations.genetics;
        for (Person baby : new ArrayList<>(sim.people)) {
            if (!baby.alive || baby.motherId < 0) continue;
            if (g.processedBabies.contains(baby.id)) continue;
            Person mother = sim.getPerson(baby.motherId);
            Person father = null;
            int fatherId = -1;
            if (mother != null && mother.conceptionFatherId >= 0) {
                fatherId = mother.conceptionFatherId;
                father = sim.getPerson(fatherId);
            }
            baby.fatherId = fatherId;
            applyAtBirth(sim, g, baby, mother, father);
            g.processedBabies.add(baby.id);
        }
        // The father's id is only needed until the baby has it; once the
        // mother is no longer pregnant it can go.
        for (Person p : sim.people) {
            if (!p.pregnant && p.conceptionFatherId >= 0) p.conceptionFatherId = -1;
        }
    }

    // ------------------------------------------------------------ daily

    /** Daily inbreeding consequences: the infant hazard, and the count
     *  of infant deaths (inbred vs outbred) for the record. */
    static void daily(Sim sim) {
        Genetics g = sim.generations.genetics;
        for (Person p : new ArrayList<>(sim.people)) {
            if (p.motherId < 0) continue;
            if (!g.birthF.containsKey(p.id)) continue;
            if (p.alive) {
                if (p.ageYears == 0 && p.ageDays < 365) {
                    double hazard = infantHazardPerDay(g.birthF.get(p.id));
                    if (hazard > 0 && sim.generationsRng.chance(hazard)) {
                        sim.die(p, Types.DeathCause.ILLNESS,
                                "died in infancy, frail from birth");
                    }
                }
            } else if (!g.infantDeathsCounted.contains(p.id)
                    && p.ageYears == 0 && p.ageDays < 365 && p.deathCause != null) {
                // Died before one year old: count it once, by F.
                // (A departed baby — none can depart — has no death
                // cause and is never counted here.)
                g.infantDeathsCounted.add(p.id);
                if (g.birthF.get(p.id) >= INBRED_THRESHOLD) g.infantDeathsInbred++;
                else g.infantDeathsOutbred++;
            }
        }
        // Adult-onset diabetes from an inherited risk: rare, slow, and
        // only for island-born adults (founders already carry their own
        // flags). The existing mechanics then do what they do — blood
        // sugar swings, and there is no metformin to spare.
        for (Person p : sim.people) {
            if (!p.alive || p.diabetic || p.motherId < 0) continue;
            if (p.ageYears < 30) continue;
            double risk = g.diabetesRisk.getOrDefault(p.id, 0.0);
            if (risk < 0.6) continue;
            if (sim.generationsRng.chance(DIABETES_ONSET_PER_DAY * risk)) {
                p.diabetic = true;
                p.body.immuneStrength = Body.clamp(p.body.immuneStrength - 10, 0, 100);
                g.diabetesOnsets++;
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                        p.firstName + " has developed diabetes, the same sickness Frank lives with. "
                        + "There is no more metformin than the few pills Frank carried ashore.");
            }
        }
    }

    // ------------------------------------------------------------ queries

    /** F recorded at a baby's birth (−1 when never recorded). */
    public double birthCoefficient(int personId) {
        Double f = birthF.get(personId);
        return f == null ? -1 : f;
    }

    /** Diabetes risk 0..1 for a person (founders: 0.85 if diabetic, else 0.10). */
    public double diabetesRiskOf(Person p) {
        if (p == null) return 0.10;
        if (p.diabetic) return 0.85;
        return diabetesRisk.getOrDefault(p.id, 0.10);
    }

    /** Build −1 (slight) .. +1 (sturdy) for a person (founders: 0). */
    public double buildOf(Person p) {
        if (p == null) return 0;
        return build.getOrDefault(p.id, 0.0);
    }

    /** Plain line for the person page: what this person inherited. */
    public static String describeInheritance(Sim sim, Person p) {
        Genetics g = sim.generations.genetics;
        StringBuilder sb = new StringBuilder();
        Person mother = p.motherId < 0 ? null : sim.getPerson(p.motherId);
        Person father = p.fatherId < 0 ? null : sim.getPerson(p.fatherId);
        if (mother != null) {
            sb.append("Child of ").append(mother.firstName);
            if (father != null) sb.append(" and ").append(father.firstName);
            else sb.append(" (father unknown)");
            sb.append(". ");
        }
        double f = g.birthCoefficient(p.id);
        if (f >= 0) {
            sb.append("Inbreeding coefficient at birth: ").append(String.format(java.util.Locale.US, "%.3f", f)).append(". ");
            if (f >= 0.25) sb.append("Born frail. ");
        }
        double b = g.buildOf(p);
        if (b >= 0.3) sb.append("Sturdily built. ");
        else if (b <= -0.3) sb.append("Slightly built. ");
        if (p.needsGlasses) sb.append("Needs glasses. ");
        double risk = g.diabetesRiskOf(p);
        if (risk >= 0.6) sb.append("A family tendency toward diabetes. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("birthF", mapToJson(birthF));
        m.put("diabetesRisk", mapToJson(diabetesRisk));
        m.put("build", mapToJson(build));
        m.put("processedBabies", new ArrayList<>(processedBabies));
        m.put("infantDeathsCounted", new ArrayList<>(infantDeathsCounted));
        m.put("birthsRecorded", birthsRecorded);
        m.put("inbredBirths", inbredBirths);
        m.put("infantDeathsInbred", infantDeathsInbred);
        m.put("infantDeathsOutbred", infantDeathsOutbred);
        m.put("diabetesOnsets", diabetesOnsets);
        return m;
    }

    void fromJson(Map<String, Object> m) {
        birthF.clear();
        birthF.putAll(mapFromJson(Json.obj(m, "birthF")));
        diabetesRisk.clear();
        diabetesRisk.putAll(mapFromJson(Json.obj(m, "diabetesRisk")));
        build.clear();
        build.putAll(mapFromJson(Json.obj(m, "build")));
        processedBabies.clear();
        for (Object o : Json.list(m, "processedBabies")) {
            if (o instanceof Number) processedBabies.add(((Number) o).intValue());
        }
        infantDeathsCounted.clear();
        for (Object o : Json.list(m, "infantDeathsCounted")) {
            if (o instanceof Number) infantDeathsCounted.add(((Number) o).intValue());
        }
        birthsRecorded = Json.integer(m, "birthsRecorded", 0);
        inbredBirths = Json.integer(m, "inbredBirths", 0);
        infantDeathsInbred = Json.integer(m, "infantDeathsInbred", 0);
        infantDeathsOutbred = Json.integer(m, "infantDeathsOutbred", 0);
        diabetesOnsets = Json.integer(m, "diabetesOnsets", 0);
    }

    private static Map<String, Object> mapToJson(Map<Integer, Double> map) {
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<Integer, Double> e : map.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    private static Map<Integer, Double> mapFromJson(Map<String, Object> m) {
        Map<Integer, Double> out = new HashMap<>();
        for (Map.Entry<String, Object> e : m.entrySet()) {
            try { out.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue()); }
            catch (Exception ignored) {}
        }
        return out;
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A person's body: every anatomical part with its own condition, vitals,
 * needs (0..100) and active conditions.
 */
public final class Body {
    // --- anatomy: condition 0..100 per part (100 = healthy), indexed by BodyPart ordinal
    public final double[] parts = new double[BodyPart.COUNT];

    // --- vitals
    public double coreTempC = 37.0;      // core temperature
    public double heartRate = 72;         // beats per minute
    public double systolic = 120;         // blood pressure
    public double diastolic = 80;
    public double bloodSugar = 95;        // mg/dL
    public double hydration = 90;         // 0..100 (mirrors thirst need, slower)
    public double bloodOxygen = 98;       // SpO2 %
    public double energy = 85;            // 0..100 fatigue reserve

    // v1.5 H8: blood. An adult carries about 5 litres; it falls as wounds
    // bleed and comes back slowly when the person is fed and watered.
    // Blood pressure (systolic/diastolic above) is derived from this in
    // Blood.deriveVitals — it is no longer a dead 120/80.
    /** Millilitres of blood in the body (~5000 when full). */
    public double bloodVolumeMl = 5000;
    /** Which blood-loss warning has already been logged (0 = none,
     *  1 = below 3500 ml, 2 = below 2500 ml, 3 = below 1800 ml). */
    public int bloodWarnLevel = 0;
    // v1.5 H10: pain, 0..100, derived from conditions and part damage
    // (see Pain.level). It gates work, sleep and mood.
    /** Current pain level, 0..100. */
    public double pain = 0;
    // v1.5 H9: immune strength, 0..100. Resistance to infection and
    // illness; grows a little with good food and rest, and a body that
    // has beaten an illness remembers it (see immunities).
    /** Immune strength, 0..100. */
    public double immuneStrength = 70;
    /** Illnesses this body has beaten and now resists, e.g. "cold",
     *  "infected wound". Acquired immunity (v1.5 H9). */
    public final List<String> immunities = new ArrayList<>();
    // v1.5 H11: teeth. A tooth whose condition reaches 0 is lost, not
    // merely hurt — one bit per tooth (see Dental), so a lost tooth
    // never silently grows back and the loss is logged exactly once.
    /** Bitmask of lost teeth: bit i (0..31) = tooth i is gone. */
    public long teethLostMask = 0;

    // --- needs, 0..100 (100 = fully satisfied)
    public double hunger = 80;
    public double thirst = 85;
    public double sleep = 80;
    public double warmth = 85;
    public double shelter = 70;
    public double safety = 70;
    public double social = 75;
    public double hygiene = 70;
    public double comfort = 70;

    public final List<BodyCondition> conditions = new ArrayList<>();

    public Body() {
        for (int i = 0; i < parts.length; i++) parts[i] = 100.0;
    }

    /** Overall physical health 0..100, worst-part weighted.
     *  v1.6 integration: was 0.6 * avg + 0.4 * worst — one damaged part
     *  (a rotten tooth, which never heals, or sunburned skin) capped
     *  whole-body health for life: measured day-180 survivors with
     *  part averages of 97-99 but health pinned at 58-60 by a single
     *  tooth at 0 or skin at 2, and every infection they caught then
     *  spiralled (health &lt; 60 worsens) to a fatal ILLNESS. A single
     *  part should drag health, not dominate it: 0.8 * avg + 0.2 * worst
     *  keeps a badly damaged body low while a mostly-sound body with
     *  one bad tooth reads as mostly sound. */
    public double overallHealth() {
        double worst = 100;
        double sum = 0;
        for (double v : parts) {
            sum += v;
            if (v < worst) worst = v;
        }
        double avg = sum / parts.length;
        return 0.8 * avg + 0.2 * worst;
    }

    public double partCondition(BodyPart part) { return parts[part.ordinal()]; }

    public void damagePart(BodyPart part, double amount) {
        parts[part.ordinal()] = clamp(parts[part.ordinal()] - amount, 0, 100);
    }

    public void healPart(BodyPart part, double amount) {
        parts[part.ordinal()] = clamp(parts[part.ordinal()] + amount, 0, 100);
    }

    public boolean hasCondition(Types.ConditionType type) {
        for (BodyCondition c : conditions) if (c.type == type) return true;
        return false;
    }

    public BodyCondition getCondition(Types.ConditionType type) {
        for (BodyCondition c : conditions) if (c.type == type) return c;
        return null;
    }

    public void addCondition(BodyCondition c) {
        BodyCondition existing = getCondition(c.type);
        if (existing != null) {
            existing.severity = Math.min(100, Math.max(existing.severity, c.severity));
            return;
        }
        conditions.add(c);
    }

    public void removeCondition(Types.ConditionType type) {
        conditions.removeIf(c -> c.type == type);
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> p = new ArrayList<>(parts.length);
        for (double v : parts) p.add(v);
        m.put("parts", p);
        m.put("coreTempC", coreTempC);
        m.put("heartRate", heartRate);
        m.put("systolic", systolic);
        m.put("diastolic", diastolic);
        m.put("bloodSugar", bloodSugar);
        m.put("hydration", hydration);
        m.put("bloodOxygen", bloodOxygen);
        m.put("energy", energy);
        // v1.5 H8/H9/H10/H11: blood, pain, immunity, lost teeth (absent in
        // older saves: tolerant defaults below).
        m.put("bloodVolumeMl", bloodVolumeMl);
        m.put("bloodWarnLevel", bloodWarnLevel);
        m.put("pain", pain);
        m.put("immuneStrength", immuneStrength);
        m.put("immunities", new ArrayList<>(immunities));
        m.put("teethLostMask", teethLostMask);
        m.put("hunger", hunger);
        m.put("thirst", thirst);
        m.put("sleep", sleep);
        m.put("warmth", warmth);
        m.put("shelter", shelter);
        m.put("safety", safety);
        m.put("social", social);
        m.put("hygiene", hygiene);
        m.put("comfort", comfort);
        List<Object> conds = new ArrayList<>();
        for (BodyCondition c : conditions) conds.add(c.toJson());
        m.put("conditions", conds);
        return m;
    }

    public static Body fromJson(Map<String, Object> m) {
        Body b = new Body();
        List<Object> p = Json.list(m, "parts");
        for (int i = 0; i < partsLength(b) && i < p.size(); i++) {
            if (p.get(i) instanceof Number) b.parts[i] = ((Number) p.get(i)).doubleValue();
        }
        b.coreTempC = Json.num(m, "coreTempC", 37.0);
        b.heartRate = Json.num(m, "heartRate", 72);
        b.systolic = Json.num(m, "systolic", 120);
        b.diastolic = Json.num(m, "diastolic", 80);
        b.bloodSugar = Json.num(m, "bloodSugar", 95);
        b.hydration = Json.num(m, "hydration", 90);
        b.bloodOxygen = Json.num(m, "bloodOxygen", 98);
        b.energy = Json.num(m, "energy", 85);
        // v1.5 H8/H9/H10/H11: older saves have none of these keys.
        b.bloodVolumeMl = Json.num(m, "bloodVolumeMl", 5000);
        b.bloodWarnLevel = Json.integer(m, "bloodWarnLevel", 0);
        b.pain = Json.num(m, "pain", 0);
        b.immuneStrength = Json.num(m, "immuneStrength", 70);
        b.immunities.clear();
        for (Object o : Json.list(m, "immunities")) {
            if (o instanceof String) b.immunities.add((String) o);
        }
        b.teethLostMask = Json.lng(m, "teethLostMask", 0);
        b.hunger = Json.num(m, "hunger", 80);
        b.thirst = Json.num(m, "thirst", 85);
        b.sleep = Json.num(m, "sleep", 80);
        b.warmth = Json.num(m, "warmth", 85);
        b.shelter = Json.num(m, "shelter", 70);
        b.safety = Json.num(m, "safety", 70);
        b.social = Json.num(m, "social", 75);
        b.hygiene = Json.num(m, "hygiene", 70);
        b.comfort = Json.num(m, "comfort", 70);
        for (Object o : Json.list(m, "conditions")) {
            if (o instanceof Map) b.conditions.add(BodyCondition.fromJson((Map<String, Object>) o));
        }
        return b;
    }

    private static int partsLength(Body b) { return b.parts.length; }
}

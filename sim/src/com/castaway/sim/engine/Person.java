package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One person on the island. Holds identity, body, mind, skills,
 * relationships, current activity and life/death state.
 */
public final class Person {
    public int id;
    public String firstName;
    public String lastName;
    public int ageYears;
    /** Age in days for infants born on the island (0 for adults). */
    public int ageDays;
    public boolean female;
    public String background;   // one-line backstory, e.g. "retired accountant"
    public String notes;        // distinguishing facts, e.g. "needs reading glasses"

    // --- durable traits from the spec
    public boolean diabetic;
    public boolean asthmatic;
    public boolean smoker;
    public boolean shellfishAllergy;
    public boolean badKnees;
    public boolean needsGlasses;
    public boolean quickTemper;
    public boolean pregnant;
    /** Sim minute the baby is due (only when pregnant). */
    public long dueMinute = -1;
    /** Id of this person's baby once born, or -1. */
    public int babyId = -1;
    /** Id of this person's mother if born on the island, or -1. */
    public int motherId = -1;
    /** Id of this person's father if born on the island, or -1
     *  (unknown — e.g. Hannah's scripted pregnancy). Set at birth by
     *  the v1.6 generations pass, from the mother's
     *  {@code conceptionFatherId}. */
    public int fatherId = -1;
    /** Id of the father of the child this person is currently pregnant
     *  with, or -1. Set at conception (Fertility.maybeConceive) and
     *  cleared by the generations pass once the baby has it. */
    public int conceptionFatherId = -1;
    /** Children this person left back home (not on the island). Rosa has
     *  two; everyone else has none. v1.8.2 facts: the "thought of their
     *  children back home" line must only fire for a person with
     *  children back home — the old gate (family trait over 70) let
     *  Hannah, pregnant with her first, think of children she does not
     *  have. Island-born children are on the island, never back home. */
    public int childrenBackHome = 0;

    // --- personal supplies carried ashore
    public int metforminPills;   // Frank
    public int inhalerPuffs;     // Kevin
    public int cigarettes;       // Rosa
    public boolean hasEpiPen;    // Sophie
    public boolean hasGlasses;   // Grace

    public final Body body = new Body();
    public final Mind mind;

    // --- skills 0..100, indexed by Types.Skill ordinal. Start ~0, grow only by doing.
    public final double[] skills = new double[Types.Skill.values().length];
    /** Attempts per skill — the audit trail proving skills only grow by doing. */
    public final int[] skillAttempts = new int[Types.Skill.values().length];
    // v1.5 H17: sim minute each skill was last practised (-1 = never, or
    // unknown for a pre-v1.5 save). Skills fade with disuse (see Skills);
    // a skill with no recorded practice never decays.
    public final long[] skillLastPracticedMinute = new long[Types.Skill.values().length];
    // v1.5 H4: what this person wears. Babies born on the island have none.
    public final java.util.List<Garment> garments = new java.util.ArrayList<>();
    // v1.8.12 W8 (W5 leftover, deep gap 17): a garment takes several
    // MAKE_CLOTHES sessions, not one resolve. Work banked toward the
    // garment this person is currently making (garment-kind name), and
    // how many sessions are banked. If what they need most changes,
    // the half-made garment is abandoned (see Clothing.makeClothes).
    public int clothesProgress;
    public String clothesKind;

    // --- relationships: affinity and trust -100..+100 vs every other person, by id
    public final Map<Integer, Double> affinity = new HashMap<>();
    public final Map<Integer, Double> trust = new HashMap<>();

    // --- current activity
    public Types.Activity activity = Types.Activity.IDLE;
    /** Minutes left on the current activity (0 = decide now). */
    public int activityMinutesLeft;
    /** Other person this activity involves, or -1. */
    public int activityTargetId = -1;
    public Types.Place location = Types.Place.BEACH;
    /** What they are working on, in plain words (for the UI "right now" line). */
    public String activityDetail = "";

    // --- life state
    public boolean alive = true;
    public Types.DeathCause deathCause;
    public long deathMinute = -1;
    /** Plain-language record of how they died (memorial text). */
    public String deathNote = "";
    // --- v1.6 escape: left the island on the raft. Not dead — alive
    // is false because they are no longer on the island, deathCause
    // stays null because their fate is unknown, and nobody was rescued.
    /** True once this person has sailed out of sight on the raft. */
    public boolean departed = false;
    /** Sim minute they sailed away (-1 = never). */
    public long departedMinute = -1;
    /** Plain-language record of the departure. */
    public String departNote = "";

    // --- maturity (PG to R): relationships and social cooldowns.
    // Added in v1.1; absent in v1.0.0 saves, which load with the defaults
    // below (no partner, all cooldowns long past).
    /** Id of this person's partner (set on a first intimate moment), or -1. */
    public int partnerId = -1;
    /** Sim minute of this person's last argument (2-day cooldown). */
    public long lastArgumentMinute = -100000;
    /** Sim minute of this person's last physical fight (14-day cooldown). */
    public long lastFightMinute = -100000;
    /** Sim minute of this person's last intimate moment (7-day cooldown). */
    public long lastIntimacyMinute = -100000;
    /** Sim minute this person last mourned a death (guards one mourning
     *  per death: a death is mourned only if it happened after this). */
    public long lastMourningMinute = -100000;

    // --- v1.6 customs: marriage and exile. Added in v1.6; absent in
    // v1.5 saves, which load with the defaults below (unmarried, not
    // exiled) — a camp that has not grown these customs yet.
    /** True once this person has been married on the island. */
    public boolean married = false;
    /** Sim minute of the wedding (-1 = never married). */
    public long weddingMinute = -1;
    /** True while this person is cast out of the camp. */
    public boolean exiled = false;
    /** Sim minute of the exile (-1 = never exiled). */
    public long exileMinute = -1;

    // --- v1.5 life-cycle: aging, development, fertility. All have
    // tolerant defaults, so v1.4.0 saves load cleanly (birthdays
    // unassigned, no milestones, no cycle yet).
    /** Day of the year (0..364) this person was born; -1 = not yet assigned. */
    public int birthDayOfYear = -1;
    /** Development milestones reached (bitmask, see Development). */
    public int milestones = 0;
    /** Sim minute the current fertility cycle started; -1 = not yet set. */
    public long cycleStartMinute = -1;
    /** Sim minute of conception for the current pregnancy; -1 if not pregnant. */
    public long conceptionMinute = -1;
    /** Pregnancy progression: 0 suspected, 1 confirmed, 2 halfway, 3 nearly due. */
    public int pregnancyStage = 0;

    // --- bookkeeping (not all shown in UI, but used by the engine)
    public long lastAteMinute = 0;
    public long lastDrankMinute = 0;
    public long lastSleptMinute = 0;
    /** Sim minute when will-to-live first dropped below 15 (for giving-up deaths). */
    public long givenUpSinceMinute = -1;
    /** Minutes spent in the current activity, for skill-gain pacing. */
    public int activityElapsed;

    // --- v1.8.12 W4 intentions (audit-1 gap 5): a standing intent —
    // the one job that is theirs to finish. Persisted in toJson /
    // fromJson below, so an intent survives save/load. See Intentions.
    /** Activity the standing intent is about (enum name), or null. */
    public String intentActivity = null;
    /** Plain-language label for the intent ("the raft"). */
    public String intentLabel = "";
    /** Sim minute the intent was set (-1 = unknown / old save). */
    public long intentSetMinute = -1;
    /** Decisions in a row where the intent's job was not among the
     *  options (stall counter for abandonment, see Agent). */
    public int intentStaleDecisions = 0;
    // v2.0 behaviour pass: something this person said they would do, out
    // loud, to someone. Not persisted — a promise lives for hours.
    // v2.0 geography: walking still owed for the last trip, where it
    // started, and until when the person is on the path.
    public int walkDebt = 0;
    public long walkingUntil = -1;
    /** v2.0: the minute a newcomer came ashore (0 for the founders and anyone from an older save). */
    public long cameMinute = 0;
    /** v2.0 out-camp: minute they went to live at the out-camp (-1 = at home), and when they mean to come back. */
    public long outSince = -1;
    public long outUntil = -1;
    public Types.Place walkFrom = null;
    /** Where the person was last minute (not saved; set on first tick). */
    public Types.Place lastPlace = null;
    public Types.Activity promiseActivity = null;
    public long promiseMinute = -1;
    public int promiseToId = -1;

    public Person(int id, String firstName, String lastName, int ageYears, boolean female,
                  String background, String notes, Mind mind) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.ageYears = ageYears;
        this.female = female;
        this.background = background;
        this.notes = notes;
        this.mind = mind;
        // v1.5 H17: -1 = never practised (a skill with no recorded
        // practice never decays).
        for (int i = 0; i < skillLastPracticedMinute.length; i++) skillLastPracticedMinute[i] = -1;
    }

    public String fullName() { return firstName + " " + lastName; }

    public double skill(Types.Skill s) { return skills[s.ordinal()]; }

    /** Grow a skill by doing. Only ever called from activity resolution. */
    public void practice(Types.Skill s, double gain) {
        practice(s, gain, -1);
    }

    /** Grow a skill by doing, recording when it was practised (for the
     *  v1.5 H17 disuse decay). Pass the current sim minute. */
    public void practice(Types.Skill s, double gain, long nowMinute) {
        int i = s.ordinal();
        skillAttempts[i]++;
        skills[i] = Body.clamp(skills[i] + gain, 0, 100);
        if (nowMinute >= 0) skillLastPracticedMinute[i] = nowMinute;
    }

    public double affinityTo(int otherId) {
        Double v = affinity.get(otherId);
        return v == null ? 0 : v;
    }

    public double trustTo(int otherId) {
        Double v = trust.get(otherId);
        return v == null ? 0 : v;
    }

    public void changeAffinity(int otherId, double delta) {
        // v2.0 realism (data check 2026-12-09): every kind act used to add its full amount, so after
        // a few months everyone liked everyone at the maximum. Warmth is now
        // harder to add the more there already is (and the same for dislike).
        double cur = affinityTo(otherId);
        if (delta > 0 && cur > 0) delta *= Math.max(0.03, 1 - cur / 95.0);
        else if (delta < 0 && cur < 0) delta *= Math.max(0.03, 1 + cur / 95.0);
        affinity.put(otherId, Body.clamp(cur + delta, -100, 100));
    }

    public void changeTrust(int otherId, double delta) {
        trust.put(otherId, Body.clamp(trustTo(otherId) + delta, -100, 100));
    }

    /** Overall condition summary for the UI: worst active condition, if any. */
    public String worstConditionText() {
        BodyCondition worst = null;
        for (BodyCondition c : body.conditions) {
            if (worst == null || c.severity > worst.severity) worst = c;
        }
        if (worst == null) return "healthy";
        String text = worst.type.name().toLowerCase().replace('_', ' ') + " (" + (int) worst.severity + "%)";
        // v1.5 H10: pain is part of the worst-condition line — the reader
        // should see that someone is hurting, not just what hurts them.
        if (body.pain > 40) text += ", in pain (" + (int) body.pain + "%)";
        return text;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("firstName", firstName);
        m.put("lastName", lastName);
        m.put("ageYears", ageYears);
        m.put("ageDays", ageDays);
        m.put("female", female);
        m.put("background", background);
        m.put("notes", notes);
        m.put("diabetic", diabetic);
        m.put("asthmatic", asthmatic);
        m.put("smoker", smoker);
        m.put("shellfishAllergy", shellfishAllergy);
        m.put("badKnees", badKnees);
        m.put("needsGlasses", needsGlasses);
        m.put("quickTemper", quickTemper);
        m.put("pregnant", pregnant);
        m.put("childrenBackHome", childrenBackHome);
        m.put("dueMinute", dueMinute);
        m.put("babyId", babyId);
        m.put("motherId", motherId);
        m.put("fatherId", fatherId);
        m.put("conceptionFatherId", conceptionFatherId);
        m.put("metforminPills", metforminPills);
        m.put("inhalerPuffs", inhalerPuffs);
        m.put("cigarettes", cigarettes);
        m.put("hasEpiPen", hasEpiPen);
        m.put("hasGlasses", hasGlasses);
        m.put("body", body.toJson());
        m.put("mind", mind.toJson());
        List<Object> sk = new ArrayList<>();
        for (double v : skills) sk.add(v);
        m.put("skills", sk);
        List<Object> at = new ArrayList<>();
        for (int v : skillAttempts) at.add(v);
        m.put("skillAttempts", at);
        // v1.5 H17: last-practised minutes for the disuse decay.
        List<Object> lp = new ArrayList<>();
        for (long v : skillLastPracticedMinute) lp.add(v);
        m.put("skillLastPracticed", lp);
        // v1.5 H4: garments worn.
        List<Object> ga = new ArrayList<>();
        for (Garment g : garments) ga.add(g.toJson());
        m.put("garments", ga);
        // v1.8.12 W8 (W5 leftover, deep gap 17): garment work in progress.
        m.put("clothesProgress", clothesProgress);
        m.put("clothesKind", clothesKind);
        Map<String, Object> aff = new HashMap<>();
        for (Map.Entry<Integer, Double> e : affinity.entrySet()) aff.put(String.valueOf(e.getKey()), e.getValue());
        m.put("affinity", aff);
        Map<String, Object> tr = new HashMap<>();
        for (Map.Entry<Integer, Double> e : trust.entrySet()) tr.put(String.valueOf(e.getKey()), e.getValue());
        m.put("trust", tr);
        m.put("activity", activity.name());
        m.put("activityMinutesLeft", activityMinutesLeft);
        m.put("activityTargetId", activityTargetId);
        m.put("activityElapsed", activityElapsed);
        // v1.8.12 W4 intentions: persisted so a standing intent survives save/load.
        m.put("intentActivity", intentActivity);
        m.put("promiseActivity", promiseActivity == null ? null : promiseActivity.name());
        m.put("promiseMinute", promiseMinute);
        m.put("walkDebt", walkDebt);
        m.put("walkingUntil", walkingUntil);
        m.put("cameMinute", cameMinute);
        m.put("lastPlace", lastPlace == null ? "" : lastPlace.name());
        m.put("outSince", outSince);
        m.put("outUntil", outUntil);
        m.put("walkFrom", walkFrom == null ? null : walkFrom.name());
        m.put("promiseToId", promiseToId);
        m.put("intentLabel", intentLabel);
        m.put("intentSetMinute", intentSetMinute);
        m.put("intentStaleDecisions", intentStaleDecisions);
        m.put("location", location.name());
        m.put("activityDetail", activityDetail);
        m.put("alive", alive);
        m.put("deathCause", deathCause == null ? null : deathCause.name());
        m.put("deathMinute", deathMinute);
        m.put("deathNote", deathNote);
        // v1.6 escape: departed, fate unknown — not dead, not rescued.
        m.put("departed", departed);
        m.put("departedMinute", departedMinute);
        m.put("departNote", departNote);
        m.put("lastAteMinute", lastAteMinute);
        m.put("lastDrankMinute", lastDrankMinute);
        m.put("lastSleptMinute", lastSleptMinute);
        m.put("givenUpSinceMinute", givenUpSinceMinute);
        m.put("partnerId", partnerId);
        // v1.6 customs: marriage and exile.
        m.put("married", married);
        m.put("weddingMinute", weddingMinute);
        m.put("exiled", exiled);
        m.put("exileMinute", exileMinute);
        m.put("lastArgumentMinute", lastArgumentMinute);
        m.put("lastFightMinute", lastFightMinute);
        m.put("lastIntimacyMinute", lastIntimacyMinute);
        m.put("lastMourningMinute", lastMourningMinute);
        // v1.5 H1/H2/H3: life-cycle state.
        m.put("birthDayOfYear", birthDayOfYear);
        m.put("milestones", milestones);
        m.put("cycleStartMinute", cycleStartMinute);
        m.put("conceptionMinute", conceptionMinute);
        m.put("pregnancyStage", pregnancyStage);
        return m;
    }

    public static Person fromJson(Map<String, Object> m) {
        Person p = new Person(
                Json.integer(m, "id", 0),
                Json.str(m, "firstName", "?"), Json.str(m, "lastName", "?"),
                Json.integer(m, "ageYears", 30), Json.bool(m, "female", false),
                Json.str(m, "background", ""), Json.str(m, "notes", ""),
                Mind.fromJson(Json.obj(m, "mind")));
        p.ageDays = Json.integer(m, "ageDays", 0);
        // v1.4 personality/memory: v1.3.0 saves have no "personality" key
        // in the mind object — seed it from the cast bio instead of
        // leaving it blank. (Island-born babies get the blank default
        // from Personality.forCastMember.)
        if (!Json.obj(m, "mind").containsKey("personality")) {
            p.mind.personality = Personality.forCastMember(p.id);
        }
        p.diabetic = Json.bool(m, "diabetic", false);
        p.asthmatic = Json.bool(m, "asthmatic", false);
        p.smoker = Json.bool(m, "smoker", false);
        p.shellfishAllergy = Json.bool(m, "shellfishAllergy", false);
        p.badKnees = Json.bool(m, "badKnees", false);
        p.needsGlasses = Json.bool(m, "needsGlasses", false);
        p.quickTemper = Json.bool(m, "quickTemper", false);
        p.pregnant = Json.bool(m, "pregnant", false);
        p.childrenBackHome = Json.integer(m, "childrenBackHome", 0);
        p.dueMinute = Json.lng(m, "dueMinute", -1);
        p.babyId = Json.integer(m, "babyId", -1);
        p.motherId = Json.integer(m, "motherId", -1);
        p.fatherId = Json.integer(m, "fatherId", -1);
        p.conceptionFatherId = Json.integer(m, "conceptionFatherId", -1);
        p.metforminPills = Json.integer(m, "metforminPills", 0);
        p.inhalerPuffs = Json.integer(m, "inhalerPuffs", 0);
        p.cigarettes = Json.integer(m, "cigarettes", 0);
        p.hasEpiPen = Json.bool(m, "hasEpiPen", false);
        p.hasGlasses = Json.bool(m, "hasGlasses", false);
        // body (replace the fresh default)
        Body b = Body.fromJson(Json.obj(m, "body"));
        System.arraycopy(b.parts, 0, p.body.parts, 0, b.parts.length);
        p.body.coreTempC = b.coreTempC; p.body.heartRate = b.heartRate;
        p.body.systolic = b.systolic; p.body.diastolic = b.diastolic;
        p.body.bloodSugar = b.bloodSugar; p.body.hydration = b.hydration;
        p.body.bloodOxygen = b.bloodOxygen; p.body.energy = b.energy;
        // v1.5 H8/H9/H10/H11: blood, pain, immunity, lost teeth.
        p.body.bloodVolumeMl = b.bloodVolumeMl; p.body.bloodWarnLevel = b.bloodWarnLevel;
        p.body.pain = b.pain; p.body.immuneStrength = b.immuneStrength;
        p.body.immunities.clear(); p.body.immunities.addAll(b.immunities);
        p.body.teethLostMask = b.teethLostMask;
        p.body.hunger = b.hunger; p.body.thirst = b.thirst; p.body.sleep = b.sleep;
        p.body.warmth = b.warmth; p.body.shelter = b.shelter; p.body.safety = b.safety;
        p.body.social = b.social; p.body.hygiene = b.hygiene; p.body.comfort = b.comfort;
        p.body.conditions.clear();
        p.body.conditions.addAll(b.conditions);
        List<Object> sk = Json.list(m, "skills");
        for (int i = 0; i < p.skills.length && i < sk.size(); i++) {
            if (sk.get(i) instanceof Number) p.skills[i] = ((Number) sk.get(i)).doubleValue();
        }
        List<Object> at = Json.list(m, "skillAttempts");
        for (int i = 0; i < p.skillAttempts.length && i < at.size(); i++) {
            if (at.get(i) instanceof Number) p.skillAttempts[i] = ((Number) at.get(i)).intValue();
        }
        // v1.5 H17: last-practised minutes; a save without them (pre-v1.5)
        // keeps the constructor default -1 (never practised = no decay).
        List<Object> lp = Json.list(m, "skillLastPracticed");
        for (int i = 0; i < p.skillLastPracticedMinute.length && i < lp.size(); i++) {
            if (lp.get(i) instanceof Number) p.skillLastPracticedMinute[i] = ((Number) lp.get(i)).longValue();
        }
        // v1.5 H4: garments; a save without them (pre-v1.5) seeds the
        // arrival outfit, so migrated castaways are not suddenly naked.
        p.garments.clear();
        for (Object o : Json.list(m, "garments")) {
            if (o instanceof Map) p.garments.add(Garment.fromJson((Map<String, Object>) o));
        }
        if (!m.containsKey("garments")) Clothing.seedArrivalOutfit(p);
        // v1.8.12 W8 (W5 leftover, deep gap 17): garment work in progress.
        p.clothesProgress = Json.integer(m, "clothesProgress", 0);
        p.clothesKind = Json.str(m, "clothesKind", null);
        for (Map.Entry<String, Object> e : Json.obj(m, "affinity").entrySet()) {
            try { p.affinity.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue()); }
            catch (Exception ignored) {}
        }
        for (Map.Entry<String, Object> e : Json.obj(m, "trust").entrySet()) {
            try { p.trust.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue()); }
            catch (Exception ignored) {}
        }
        try { p.activity = Types.Activity.valueOf(Json.str(m, "activity", "IDLE")); }
        catch (IllegalArgumentException ignored) { p.activity = Types.Activity.IDLE; }
        p.activityMinutesLeft = Json.integer(m, "activityMinutesLeft", 0);
        p.activityTargetId = Json.integer(m, "activityTargetId", -1);
        p.activityElapsed = Json.integer(m, "activityElapsed", 0);
        // v1.8.12 W4 intentions: old saves have none of these — no intent yet.
        p.intentActivity = Json.str(m, "intentActivity", null);
        String pa = Json.str(m, "promiseActivity", null);
        if (pa != null) { try { p.promiseActivity = Types.Activity.valueOf(pa); } catch (IllegalArgumentException ignored) {} }
        p.promiseMinute = Json.lng(m, "promiseMinute", -1);
        p.walkDebt = Json.integer(m, "walkDebt", 0);
        p.walkingUntil = Json.lng(m, "walkingUntil", -1);
        p.cameMinute = Json.lng(m, "cameMinute", 0);
        try {
            String lpl = Json.str(m, "lastPlace", "");
            p.lastPlace = lpl.isEmpty() ? null : Types.Place.valueOf(lpl);
        } catch (IllegalArgumentException e) { p.lastPlace = null; }
        p.outSince = Json.lng(m, "outSince", -1);
        p.outUntil = Json.lng(m, "outUntil", -1);
        String wf = Json.str(m, "walkFrom", null);
        if (wf != null) { try { p.walkFrom = Types.Place.valueOf(wf); } catch (IllegalArgumentException ignored) {} }
        p.promiseToId = Json.integer(m, "promiseToId", -1);
        p.intentLabel = Json.str(m, "intentLabel", "");
        p.intentSetMinute = Json.lng(m, "intentSetMinute", -1);
        p.intentStaleDecisions = Json.integer(m, "intentStaleDecisions", 0);
        try { p.location = Types.Place.valueOf(Json.str(m, "location", "BEACH")); }
        catch (IllegalArgumentException ignored) { p.location = Types.Place.BEACH; }
        p.activityDetail = Json.str(m, "activityDetail", "");
        p.alive = Json.bool(m, "alive", true);
        String dc = Json.str(m, "deathCause", null);
        if (dc != null) {
            try { p.deathCause = Types.DeathCause.valueOf(dc); } catch (IllegalArgumentException ignored) {}
        }
        p.deathMinute = Json.lng(m, "deathMinute", -1);
        p.deathNote = Json.str(m, "deathNote", "");
        // v1.6 escape: older saves have none of these — nobody has
        // departed yet, so the defaults (not departed) apply.
        p.departed = Json.bool(m, "departed", false);
        p.departedMinute = Json.lng(m, "departedMinute", -1);
        p.departNote = Json.str(m, "departNote", "");
        p.lastAteMinute = Json.lng(m, "lastAteMinute", 0);
        p.lastDrankMinute = Json.lng(m, "lastDrankMinute", 0);
        p.lastSleptMinute = Json.lng(m, "lastSleptMinute", 0);
        p.givenUpSinceMinute = Json.lng(m, "givenUpSinceMinute", -1);
        p.partnerId = Json.integer(m, "partnerId", -1);
        // v1.6 customs: older saves have none of these; the defaults
        // above (unmarried, not exiled) apply.
        p.married = Json.bool(m, "married", false);
        p.weddingMinute = Json.lng(m, "weddingMinute", -1);
        p.exiled = Json.bool(m, "exiled", false);
        p.exileMinute = Json.lng(m, "exileMinute", -1);
        p.lastArgumentMinute = Json.lng(m, "lastArgumentMinute", -100000);
        p.lastFightMinute = Json.lng(m, "lastFightMinute", -100000);
        p.lastIntimacyMinute = Json.lng(m, "lastIntimacyMinute", -100000);
        p.lastMourningMinute = Json.lng(m, "lastMourningMinute", -100000);
        // v1.5 H1/H2/H3: older saves have none of these; the defaults
        // above (unassigned birthday, no milestones, no cycle) apply.
        p.birthDayOfYear = Json.integer(m, "birthDayOfYear", -1);
        p.milestones = Json.integer(m, "milestones", 0);
        p.cycleStartMinute = Json.lng(m, "cycleStartMinute", -1);
        p.conceptionMinute = Json.lng(m, "conceptionMinute", -1);
        p.pregnancyStage = Json.integer(m, "pregnancyStage", 0);
        return p;
    }
}

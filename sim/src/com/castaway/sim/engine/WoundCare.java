package com.castaway.sim.engine;

/**
 * Wound care (v1.5 H7). Infection is the island's main killer and until now
 * the group had no way to fight it except a herb poultice once a wound was
 * already infected. Wound care closes that gap:
 *
 * <ul>
 *   <li>cleaning a cut or bite with fresh water washes the dirt out —
 *       a cleaned wound is far less likely to infect;</li>
 *   <li>a dressing of woven fibre, bound over the wound, slows bleeding
 *       and helps it close;</li>
 *   <li>a splint of fibre and wood holds a broken bone straight — an
 *       unsplinted fracture does not knit, it gets worse.</li>
 * </ul>
 *
 * <p>Dressings cost island fibre (1 for a bandage, 2 for a splint); herb
 * leaves can dress a wound for free while a poultice is being applied
 * (see {@link #dressWoundWithHerbs}). All randomness flows through
 * {@code sim.rng}; all state lives on the {@link BodyCondition} itself
 * (cleaned / bandaged / splinted), so it persists with the save.
 */
public final class WoundCare {

    private WoundCare() {}

    /** Fibre cost of one dressing (a bandage). */
    public static final int DRESSING_FIBRE_COST = 1;
    /** Fibre cost of one splint. */
    public static final int SPLINT_FIBRE_COST = 2;

    /** Is there fibre to make a dressing with? */
    public static boolean hasFibre(Sim sim) {
        return sim.island.resource(Types.Resource.FIBRE) >= DRESSING_FIBRE_COST;
    }

    // v1.8.12 W3 (research R6): clean-water irrigation vs seawater.
    // Irrigation with the cleanest fresh water is the only thing that
    // makes a wound clean and knocks its local infection load down;
    // seawater is ~3.5% salt (medical saline is 0.9%) — hypertonic,
    // drawing water out of exposed cells — and microbe-laden, so
    // rinsing a wound with it WORSENS the infection. Never a treatment.
    /** Irrigate a wound with clean fresh water: nearly clean, local
     *  infection load halved. Sets cleaned. */
    public static void irrigateCleanWater(Sim sim, BodyCondition wound) {
        if (wound == null) return;
        wound.cleanliness = 0.95;
        wound.infection = Math.max(0, wound.infection - 0.5);
        wound.cleaned = true;
    }

    /** Rinse a wound with seawater: dirtier, local infection load up
     *  by a quarter. The wound is NOT cleaned by this. */
    public static void rinseSeawater(Sim sim, BodyCondition wound) {
        if (wound == null) return;
        wound.cleanliness = Math.max(0, wound.cleanliness - 0.3);
        wound.infection = Math.min(1, wound.infection + 0.25);
    }

    /** Heat/humidity multiplier for wound infection growth, 1.0 in
     *  cool dry weather up to ~2.3 in tropical heat and humidity.
     *  Deterministic on island state, no RNG draw. */
    public static double heatHumidityFactor(Sim sim) {
        double f = 1.0;
        if (sim.island.tempC > 30) f *= 1.5;
        else if (sim.island.tempC > 26) f *= 1.2;
        if (sim.island.humidity > 80) f *= 1.5;
        else if (sim.island.humidity > 65) f *= 1.2;
        return f;
    }

    /** Is this condition an open wound that wound care can help? */
    public static boolean isOpenWound(BodyCondition c) {
        if (isInsectBite(c)) return false; // v2.0 realism pass (Pedro 2026-12-09): nobody bandages a mosquito bite
        return c.type == Types.ConditionType.CUT || c.type == Types.ConditionType.BITE
                || c.type == Types.ConditionType.BLISTER;
    }

    /** Insect and ant bites: an itch, not a wound. */
    public static boolean isInsectBite(BodyCondition c) {
        return c.type == Types.ConditionType.BITE && c.note != null
                && (c.note.equals("insect bites") || c.note.equals("ant bites"));
    }

    /** The worst open wound on a person that still needs tending, or null. */
    /** Current sim minute, refreshed by the callers that hold a Sim. */
    static long tendClock = 0;

    public static BodyCondition worstUntendedWound(Person p) {
        BodyCondition worst = null;
        for (BodyCondition c : p.body.conditions) {
            if (!isOpenWound(c)) continue;
            if (c.cleaned && c.bandaged) continue;
            // v2.0 behaviour pass: a wound somebody dressed in the last
            // twelve hours is left alone. (Before: a seawater rinse never
            // counted, so four people rinsed the same cut inside twenty minutes.)
            if (c.bandaged && c.tendedMinute >= 0 && tendClock - c.tendedMinute < 720) continue;
            if (worst == null || c.severity > worst.severity) worst = c;
        }
        return worst;
    }

    /** The worst unsplinted fracture on a person, or null. */
    public static BodyCondition unsplintedFracture(Person p) {
        for (BodyCondition c : p.body.conditions) {
            if (c.type == Types.ConditionType.FRACTURE && !c.splinted) return c;
        }
        return null;
    }

    /**
     * Who most needs wound care right now — the person (self included)
     * with the worst untended wound or unsplinted fracture — or null
     * when nobody needs it or there is no fibre to dress with.
     */
    public static Person findPatient(Sim sim, Person self) {
        tendClock = sim.elapsedMinutes;
        // v1.8.12 W8: a systemic INFECTION outranks a cut — and its
        // treatment is a leaf poultice, not a fibre dressing, so it is
        // scored BEFORE the fibre gate: a camp out of fibre still tends
        // its feverish. Score 50 + severity, so a feverish infection
        // (sev > 50) beats even an unsplinted fracture for the next
        // pair of hands, while a mild one waits behind real wounds.
        Person infected = null;
        double infectedScore = 0;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            if (Escape.isAway(sim, p.id)) continue;
            BodyCondition inf = p.body.getCondition(Types.ConditionType.INFECTION);
            if (inf != null && inf.severity > 30) {
                double score = 50 + inf.severity + (p.id == self.id ? 1 : 0);
                if (score > infectedScore) { infectedScore = score; infected = p; }
            }
        }
        if (!hasFibre(sim)) return infected;
        Person worst = infected;
        double worstScore = infectedScore;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            if (Escape.isAway(sim, p.id)) continue;
            double score = 0;
            BodyCondition f = unsplintedFracture(p);
            if (f != null) score = Math.max(score, 60 + f.severity);
            BodyCondition w = worstUntendedWound(p);
            if (w != null) score = Math.max(score, w.severity);
            // Your own wound hurts more than someone else's, all else equal.
            if (p.id == self.id) score += 1;
            if (score > worstScore) { worstScore = score; worst = p; }
        }
        // Only worth the fibre and the hour when the wound matters.
        if (worst == null || worstScore < 12) return null;
        return worst;
    }

    /** Should this person spend time tending a wound right now? */
    public static boolean needsCare(Sim sim, Person self) {
        return findPatient(sim, self) != null;
    }

    /**
     * Resolve a TEND_WOUND activity. The healer tends their target
     * (activityTargetId, or themself): a fracture gets splinted first,
     * otherwise the worst open wound gets cleaned and bound with a
     * fibre dressing. Practises HEALING; the patient remembers being
     * cared for.
     */
    public static void resolveTendWound(Sim sim, Person healer) {
        long now = sim.elapsedMinutes;
        Person patient = sim.getPerson(healer.activityTargetId);
        if (patient == null || !patient.alive) patient = healer;
        BodyCondition fracture = unsplintedFracture(patient);
        if (fracture != null && sim.island.resource(Types.Resource.FIBRE) >= SPLINT_FIBRE_COST) {
            sim.island.addResource(Types.Resource.FIBRE, -SPLINT_FIBRE_COST);
            fracture.splinted = true;
            fracture.treated = true;
            healer.practice(Types.Skill.HEALING, 0.4, now);
            String partName = fracture.part == null ? "the break" : fracture.part.displayName;
            sim.log(now, EventLog.HEALTH, healer.id,
                    healer.firstName + " bound " + patient.firstName + "'s " + partName
                    + " straight with a splint of wood and fibre. It can start to knit now.");
            noteCare(sim, healer, patient, "splinted my broken " + partName);
            return;
        }
        // v1.8.12 W8: a systemic INFECTION is treated here too, not
        // only by a lucky herb gather — a leaf poultice on the wound
        // it came from, no fibre needed. Same effect as the herb path
        // (treated=true, severity -12), so the treated infection then
        // falls on its own (fast at rest, slow while working). The
        // source wound is dressed with the leaves as well.
        BodyCondition inf = patient.body.getCondition(Types.ConditionType.INFECTION);
        if (inf != null && inf.severity > 0) {
            inf.treated = true;
            inf.severity = Math.max(0, inf.severity - 12);
            healer.practice(Types.Skill.HEALING, 0.3, now);
            dressWoundWithHerbs(sim, healer, patient);
            sim.log(now, EventLog.HEALTH, healer.id, Phrasing.pick(sim,
                    healer.firstName + " put a poultice of chewed leaves on " + patient.firstName
                            + "'s feverish wound, and bound it tight. The fever has to break.",
                    healer.firstName + " cleaned " + patient.firstName + "'s infected wound with leaves and clean water, and dressed it.",
                    healer.firstName + " treated " + patient.firstName + "'s wound with a poultice of leaves — it was hot and angry, and needed it.",
                    healer.firstName + " tended the infection in " + patient.firstName + "'s wound, leaves and clean water, and stayed with "
                            + Phrasing.obj(patient) + " a while after."));
            noteCare(sim, healer, patient, "treated my wound when it was getting bad");
            return;
        }
        BodyCondition wound = worstUntendedWound(patient);
        if (wound == null) return;
        // v2.0 Phase 2c rebuild (D1): a dressing is charged only when
        // the wound is not already bandaged. A seawater-rinsed wound
        // stays untended until it gets a clean-water wash, so healers
        // re-wash it — but re-washing a dressing that is already on
        // costs no fresh fibre.
        if (!wound.bandaged && sim.island.resource(Types.Resource.FIBRE) < DRESSING_FIBRE_COST) return;
        if (!wound.bandaged) sim.island.addResource(Types.Resource.FIBRE, -DRESSING_FIBRE_COST);
        // v1.8.12 W3 (research R6): the wash is only as good as the
        // water on hand. Stored fresh water (or the salvage stock)
        // irrigates the wound clean; with none on hand, the healer
        // rinses with seawater — and the wound is worse for it (see
        // rinseSeawater). Either way a dressing goes on, but a
        // seawater-rinsed wound keeps its dirt. The rinse itself costs
        // no stored water — a cupful from the stream, not a drinking
        // portion: charging 0.5L per tending drained the camp's stores
        // and starved a fractured Maya in probe (d) (water-off diag:
        // seeds 7/42/1234 survive, water-on: 4/5 dead of hunger).
        boolean freshWater = sim.island.storedWaterLitres(now) >= 0.5
                || sim.island.salvageWaterLitresLeft >= 0.5;
        if (freshWater) {
            irrigateCleanWater(sim, wound);
        } else {
            rinseSeawater(sim, wound);
        }
        wound.bandaged = true;
        wound.tendedMinute = sim.elapsedMinutes;
        wound.treated = true;
        // v1.6 knowledge: a lost medicine craft means guesswork bandaging.
        wound.severity = Math.max(0, wound.severity - Knowledge.treatmentRelief(sim, healer));
        healer.practice(Types.Skill.HEALING, 0.3, now);
        String partName = wound.part == null ? "the wound" : wound.part.displayName;
        String woundWord = wound.type == Types.ConditionType.BITE ? "bite"
                : wound.type == Types.ConditionType.BLISTER ? "blister" : "cut";
        if (patient.id == healer.id) {
            sim.log(now, EventLog.HEALTH, healer.id,
                    freshWater
                            ? healer.firstName + " washed out the " + woundWord + " on their " + partName
                            + " with clean water and bound it with a clean dressing."
                            : healer.firstName + " rinsed the " + woundWord + " on their " + partName
                            + " with seawater — there was no fresh water to spare — and bound it. The salt stung, and the wound looked angrier after.");
        } else {
            sim.log(now, EventLog.HEALTH, healer.id,
                    freshWater
                            ? healer.firstName + " washed out the " + woundWord + " on " + patient.firstName + "'s "
                            + partName + " with clean water and bound it with a clean dressing."
                            : healer.firstName + " rinsed the " + woundWord + " on " + patient.firstName + "'s "
                            + partName + " with seawater — there was no fresh water to spare — and bound it. The salt stung, and the wound looked angrier after.");
            noteCare(sim, healer, patient, "cleaned and bandaged my " + woundWord);
        }
    }

    /**
     * Dress a wound with chewed herb leaves while a poultice is being
     * applied (called from the herb-treatment path in Agent). No fibre
     * needed — the leaves are the dressing.
     */
    public static void dressWoundWithHerbs(Sim sim, Person healer, Person patient) {
        if (patient == null || !patient.alive) return;
        BodyCondition wound = worstUntendedWound(patient);
        if (wound == null) return;
        wound.cleaned = true;
        wound.bandaged = true;
        wound.tendedMinute = sim.elapsedMinutes;
        wound.treated = true;
        // v1.8.12 W3 (research R6): chewed leaves clean the wound a
        // little and knock the local infection load down — not as good
        // as clean-water irrigation, better than nothing.
        wound.cleanliness = Math.max(wound.cleanliness, 0.7);
        wound.infection = Math.max(0, wound.infection - 0.3);
        String partName = wound.part == null ? "the wound" : wound.part.displayName;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, healer.id,
                healer.firstName + " cleaned " + patient.firstName + "'s " + partName
                + " with chewed leaves and bound it up.");
    }

    /** How much a wound's chance of infecting is multiplied by its
     *  care. v1.8.12 W3 (research R6): cleanliness is the driver now —
     *  a freshly irrigated wound (cleanliness ~0.95) is ~4x less likely
     *  to turn than a dirty one (~0.3), and a dressing on top still
     *  helps by keeping new dirt out. */
    public static double infectionChanceFactor(BodyCondition c) {
        double f = 0.25 + 0.75 * (1.0 - Body.clamp(c.cleanliness, 0, 1));
        if (c.bandaged) f *= 0.55; // a clean dressing keeps new dirt out
        return f;
    }

    /** How much a wound's bleeding is multiplied by its care. */
    public static double bleedFactor(BodyCondition c) {
        return c.bandaged ? 0.15 : 1.0; // a bound wound barely bleeds
    }

    /** How much faster a wound closes when it has been cared for. */
    public static double healRateFactor(BodyCondition c) {
        double f = 1.0;
        if (c.cleaned) f *= 1.25;
        if (c.bandaged) f *= 1.5;
        return f;
    }

    private static void noteCare(Sim sim, Person healer, Person patient, String memoryText) {
        if (patient.id == healer.id) return;
        patient.mind.rememberEvent(healer.firstName + " " + memoryText + ".",
                Memory.KINDNESS_RECEIVED, 45, sim.elapsedMinutes, healer.id);
        healer.mind.rememberEvent("I tended " + patient.firstName + "'s wound.",
                Memory.KINDNESS_GIVEN, 25, sim.elapsedMinutes, patient.id);
        sim.relationships.noteKindness(sim, healer, patient, 5);
    }
}

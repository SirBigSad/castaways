package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9.1 longevity group L4 — Pair formation: adults pairing off into
 * lasting households, so the second generation actually arrives.
 *
 * <p>What it does, in one daily pass (slot 24, daytime — everyone it
 * names is awake). It builds on the systems that already exist and
 * replaces none of them:
 *
 * <ul>
 *   <li><b>Households.</b> When two living adults are partners
 *       ({@code partnerId} set mutually — by
 *       {@link LoveGriefPower}'s courtships or by
 *       {@link Maturity}'s first intimacy, both of which already set
 *       it), they form a household: a lasting unit with a formed day,
 *       a married day when Customs marries them, and a list of the
 *       children born into it. A household ends when a partner dies
 *       or sails away — logged once, the survivor named — and a
 *       widowed survivor who partners again forms a new household.
 *       Households are the unit the second generation grows up in.</li>
 *   <li><b>Shared life deepens the bond.</b> Household partners gain a
 *       little affinity and trust toward each other every day they are
 *       both alive, and a little hope each — a home steadies people.
 *       That is the whole fertility lever, and it is deliberately
 *       indirect: higher mutual affinity means more evenings together
 *       under {@link Maturity}'s dusk check, and more intimate moments
 *       means more conception rolls under {@link Fertility} — the
 *       existing funnel, untouched, never bypassed. No conception is
 *       ever forced, no gate is ever lowered, no baby is ever spawned
 *       by this class.</li>
 *   <li><b>Nudges toward pairing.</b> Free adults (unpartnered, or
 *       widowed / left behind past the same thirty-day mourning month
 *       {@link LoveGriefPower} honours) whose mutual affinity is
 *       already warm (20–40, below courtship's 40 threshold) sometimes
 *       grow closer by working side by side — a small affinity and
 *       trust gain, at most one nudge per pair per month, one line
 *       when it happens. It feeds courtship; it never skips it.</li>
 *   <li><b>Children belong to a household.</b> When a baby is born to a
 *       mother in an active household, the child joins it, and the
 *       birth is logged as a household event as well as a birth. The
 *       household's children are how the colony counts its second
 *       generation — and {@link #secondGenAdults} counts the
 *       island-born who have come of age (18), the gate the longevity
 *       pass is proving.</li>
 * </ul>
 *
 * <p>Balance: a household adds at most +0.5 affinity a day between
 * partners who already like each other (clamped at 100, where most
 * partners already sit), +1 hope each, and nudges of +2 affinity a
 * month at most per pair. No food, no resources, no new death paths,
 * no changes to any settled fix. Children arrive only through the
 * existing intimacy/conception/birth funnel — more of them, over
 * years, because more couples stay close, not because the odds
 * changed.
 *
 * <p>All randomness flows through {@code sim.pairFormationRng}, a
 * dedicated stream seeded from the world seed, so this system never
 * re-rolls the world's luck. All text goes through {@link Phrasing}
 * variant pools and {@link Sim#log}, so the uniqueness guard applies.
 * State lives on {@link Sim#pairFormation} and persists in JSON with
 * tolerant defaults — an older save loads with no households, and
 * existing partners form them on the first tick.
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at the slot-24
 * minute (hook line marked {@code // v1.9.1 longevity L4:}).
 */
public final class PairFormation {

    // ------------------------------------------------------------ tuning
    /** Mourning month before a widowed / left-behind person may pair again (mirrors LoveGriefPower). */
    static final long WIDOW_GRACE_DAYS = 30;
    /** Daily affinity gain between household partners. */
    static final double HOUSEHOLD_AFFINITY_DAY = 0.5;
    /** Daily trust gain between household partners. */
    static final double HOUSEHOLD_TRUST_DAY = 0.3;
    /** Daily hope gain for each household member. */
    static final int HOUSEHOLD_HOPE_DAY = 1;
    /** Affinity band a nudge can lift a pair from (below courtship's 40). */
    static final double NUDGE_MIN_AFFINITY = 20;
    static final double NUDGE_MAX_AFFINITY = 40;
    /** Daily chance a warm free pair grows closer. */
    static final double NUDGE_DAILY_P = 0.06;
    /** Days between nudges for the same pair. */
    static final long NUDGE_COOLDOWN_DAYS = 30;
    /** Affinity / trust gained by one nudge, each way. */
    static final double NUDGE_AFFINITY = 2;
    static final double NUDGE_TRUST = 1;
    /** v2.0 Phase 2b: daily chance a household that is together in the
     *  evening shares a meal. Log-only. */
    static final double SHARED_MEAL_DAILY_P = 0.25;

    // ------------------------------------------------------------ records

    /** One household: two partners, and the children born into it. */
    public static final class Household {
        public int id;
        public int aId;
        public int bId;
        public long formedMinute;
        /** Sim minute the couple married (-1 = not married yet). */
        public long marriedMinute = -1;
        /** Sim minute the household ended (-1 = still standing). */
        public long endedMinute = -1;
        /** "died" or "sailed away" ("" while standing). */
        public String endReason = "";
        /** Ids of the children born into this household. */
        public final List<Integer> children = new ArrayList<>();
        /** Ids of the grandchildren: babies born to this household's own
         *  children, once they have grown up and had babies of their own
         *  (v2.0 Phase 2b — extended families). */
        public final List<Integer> grandchildren = new ArrayList<>();

        public Household() {}

        public Household(int id, int aId, int bId, long formedMinute) {
            this.id = id;
            this.aId = aId;
            this.bId = bId;
            this.formedMinute = formedMinute;
        }

        /** True while both partners live on the island. */
        public boolean active() { return endedMinute < 0; }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("id", id);
            m.put("a", aId);
            m.put("b", bId);
            m.put("formed", formedMinute);
            m.put("married", marriedMinute);
            m.put("ended", endedMinute);
            m.put("endReason", endReason);
            List<Object> ch = new ArrayList<>(children);
            m.put("children", ch);
            // v2.0 Phase 2b: extended families. Absent in older saves.
            List<Object> gc = new ArrayList<>(grandchildren);
            m.put("grandchildren", gc);
            return m;
        }

        public static Household fromJson(Map<String, Object> m) {
            Household h = new Household(Json.integer(m, "id", 0), Json.integer(m, "a", -1),
                    Json.integer(m, "b", -1), Json.lng(m, "formed", 0));
            h.marriedMinute = Json.lng(m, "married", -1);
            h.endedMinute = Json.lng(m, "ended", -1);
            h.endReason = Json.str(m, "endReason", "");
            for (Object o : Json.list(m, "children")) {
                if (o instanceof Number) h.children.add(((Number) o).intValue());
            }
            // v2.0 Phase 2b: absent in older saves — the record starts empty.
            for (Object o : Json.list(m, "grandchildren")) {
                if (o instanceof Number) h.grandchildren.add(((Number) o).intValue());
            }
            return h;
        }
    }

    // ------------------------------------------------------------ state
    /** Households, oldest first (ended ones kept, for the record). */
    public final List<Household> households = new ArrayList<>();
    /** Next household id. */
    public int nextHouseholdId = 0;
    /** Babies already assigned to a household (personId set). */
    public final List<Integer> knownChildIds = new ArrayList<>();
    /** Last nudge minute per pair ("a-b", low id first). */
    public final Map<String, Long> lastNudgeMinute = new HashMap<>();

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int householdsFormed;
    public int householdsEnded;
    public int childrenBornInHouseholds;
    public int pairingsNudged;
    public int marriagesInHouseholds;
    /** v2.0 Phase 2b: grandchildren recorded in their grandparents' household. */
    public int grandchildrenBorn;
    /** v2.0 Phase 2b: evening household meals shared (log-only). */
    public int sharedMeals;

    // ------------------------------------------------------------ queries

    /** The active household a person belongs to, or null. */
    public Household householdOf(Sim sim, Person p) {
        if (p == null) return null;
        for (Household h : households) {
            if (h.active() && (h.aId == p.id || h.bId == p.id)) return h;
        }
        return null;
    }

    /** Active households standing right now. */
    public int activeHouseholds() {
        int n = 0;
        for (Household h : households) if (h.active()) n++;
        return n;
    }

    /** Island-born people who have come of age (18): the second
     *  generation, grown up. */
    public int secondGenAdults(Sim sim) {
        int n = 0;
        for (Person p : sim.people) {
            if (!p.alive || p.motherId < 0) continue;
            if (Development.isAdult(p)) n++;
        }
        return n;
    }

    /** Children born on the island, living or dead (motherId set). */
    public int islandBornCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.motherId >= 0) n++;
        return n;
    }

    /** True when this person may start a NEW pairing: unpartnered, or
     *  widowed / left behind and past the mourning month — the same
     *  rule LoveGriefPower's courtships honour. */
    public static boolean freeToPair(Sim sim, Person p) {
        if (p == null) return false;
        Person partner = livingPartner(sim, p);
        if (partner != null) return false;
        if (p.partnerId < 0) return true;
        Person old = sim.getPerson(p.partnerId);
        if (old == null) return true;
        long since = old.departed ? old.departedMinute : old.deathMinute;
        if (since < 0) return true;
        return sim.elapsedMinutes - since >= WIDOW_GRACE_DAYS * Sim.DAY_MINUTES;
    }

    /** The living partner, or null when this person has none. */
    public static Person livingPartner(Sim sim, Person p) {
        if (p == null || p.partnerId < 0) return null;
        Person partner = sim.getPerson(p.partnerId);
        return (partner != null && partner.alive) ? partner : null;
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

    /** Once a day at the slot-24 minute (daytime content). */
    public void tickDaily(Sim sim) {
        formHouseholds(sim);
        maintainHouseholds(sim);
        assignChildren(sim);
        nudgePairings(sim);
    }

    /** Partners without a household get one. */
    private void formHouseholds(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person a : sim.people) {
            if (!a.alive || !Development.isAdult(a) || a.exiled) continue;
            Person b = livingPartner(sim, a);
            if (b == null || !Development.isAdult(b) || b.exiled) continue;
            if (a.id >= b.id) continue; // each pair once
            if (householdOf(sim, a) != null) continue;
            Household h = new Household(nextHouseholdId++, a.id, b.id, now);
            if (a.married && b.married) h.marriedMinute = Math.max(a.weddingMinute, b.weddingMinute);
            households.add(h);
            householdsFormed++;
            a.changeAffinity(b.id, 3);
            b.changeAffinity(a.id, 3);
            if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) continue;
            sim.log(now, EventLog.SOCIAL, a.id, dayTag(sim, Phrasing.pick(sim, sim.pairFormationRng,
                    a.firstName + " and " + b.firstName + " have made a household together — their own corner of the camp, their own fire to keep, their own life to build.",
                    "It is settled now: " + a.firstName + " and " + b.firstName + " share a household. They eat together, sleep under the same roof, and look after each other first.",
                    a.firstName + " and " + b.firstName + " have set up house together. The camp has one more household in it, and one less pair of people living alone.",
                    "A household, made of two people who chose each other: " + a.firstName + " and " + b.firstName + " have moved in together, properly, and the camp knows it.")));
        }
    }

    /** Standing households deepen; ended ones are closed and logged once. */
    private void maintainHouseholds(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Household h : households) {
            if (!h.active()) continue;
            Person a = sim.getPerson(h.aId);
            Person b = sim.getPerson(h.bId);
            boolean aGone = a == null || !a.alive;
            boolean bGone = b == null || !b.alive;
            if (aGone || bGone) {
                Person lost = aGone ? a : b;
                Person left = aGone ? b : a;
                h.endedMinute = now;
                h.endReason = (lost != null && lost.departed) ? "sailed away" : "died";
                householdsEnded++;
                if (left != null && left.alive) {
                    String lostName = lost == null ? "Someone" : lost.firstName;
                    // v2.0 Phase 2c rebuild: a sleeping survivor is not
                    // named in the line (the formation branch's SLEEP
                    // guard, mirrored) — the sleep probe exempts -1.
                    int leftId = (left.activity == Types.Activity.SLEEP) ? -1 : left.id;
                    sim.log(now, EventLog.SOCIAL, leftId, dayTag(sim, Phrasing.pick(sim, sim.pairFormationRng,
                            "The household " + left.firstName + " shared with " + lostName + " is ended — "
                                    + ("sailed away".equals(h.endReason) ? lostName + " sailed away, and " + Phrasing.subj(left) + " keeps the house alone now."
                                            : lostName + " is gone, and " + left.firstName + " keeps the house alone now, and the empty side of it."),
                            left.firstName + " is alone in the household now. " + lostName
                                    + ("sailed away".equals(h.endReason) ? " sailed away, and the house feels bigger and emptier for it."
                                            : " is dead, and the house is quiet in a way it never was before."),
                            "A household has ended: " + lostName + " is gone, and " + left.firstName + " carries on alone in the house they shared.")));
                }
                continue;
            }
            // Both alive: shared life deepens the bond, a little at a time.
            a.changeAffinity(b.id, HOUSEHOLD_AFFINITY_DAY);
            b.changeAffinity(a.id, HOUSEHOLD_AFFINITY_DAY);
            a.changeTrust(b.id, HOUSEHOLD_TRUST_DAY);
            b.changeTrust(a.id, HOUSEHOLD_TRUST_DAY);
            a.mind.hope = Mind.clamp(a.mind.hope + HOUSEHOLD_HOPE_DAY);
            b.mind.hope = Mind.clamp(b.mind.hope + HOUSEHOLD_HOPE_DAY);
            if (h.marriedMinute < 0 && a.married && b.married) {
                h.marriedMinute = Math.max(a.weddingMinute, b.weddingMinute);
                marriagesInHouseholds++;
            }
        }
    }

    /** New babies join their mother's household. */
    private void assignChildren(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (p.motherId < 0) continue;
            if (knownChildIds.contains(p.id)) continue;
            knownChildIds.add(p.id);
            Person mother = sim.getPerson(p.motherId);
            // v2.0 Phase 2b: a baby born to a household's own child makes
            // the household grandparents — recorded even when the baby
            // itself joins no household.
            maybeGrandchild(sim, mother, p);
            Household h = mother == null ? null : householdOf(sim, mother);
            if (h == null) continue;
            h.children.add(p.id);
            childrenBornInHouseholds++;
            Person father = sim.getPerson(h.aId == mother.id ? h.bId : h.aId);
            String fatherName = father == null ? "her household" : father.firstName;
            sim.log(now, EventLog.BIRTH, mother.id, dayTag(sim, Phrasing.pick(sim, sim.pairFormationRng,
                    mother.firstName + " and " + fatherName + "'s baby, " + p.firstName
                            + ", has joined their household — one more mouth, one more pair of hands one day, one more reason to keep the house standing.",
                    "There is a baby in the household now: " + p.firstName + ", born to " + mother.firstName + " and " + fatherName + ". The household has grown.",
                    mother.firstName + "'s baby " + p.firstName + " belongs to the household " + mother.firstName + " shares with " + fatherName + " — the second generation, under their roof.")));
        }
    }

    /** v2.0 Phase 2b — extended families: when a baby is born to a mother
     *  who grew up in a household, that household gains a grandchild.
     *  Recorded once, with one line. No stat changes: kinship is a fact
     *  on the record, not a lever. */
    void maybeGrandchild(Sim sim, Person mother, Person baby) {
        if (mother == null || baby == null) return;
        for (Household h : households) {
            if (!h.active()) continue;
            if (!h.children.contains(mother.id)) continue;
            if (h.grandchildren.contains(baby.id)) return;
            h.grandchildren.add(baby.id);
            grandchildrenBorn++;
            Person gp1 = sim.getPerson(h.aId);
            Person gp2 = sim.getPerson(h.bId);
            String gp1Name = gp1 == null ? "Someone" : gp1.firstName;
            String gp2Name = gp2 == null ? "someone" : gp2.firstName;
            Person logPerson = gp1 == null ? gp2 : gp1;
            if (logPerson == null) return;
            sim.log(sim.elapsedMinutes, EventLog.BIRTH, logPerson.id, dayTag(sim, Phrasing.pick(sim, sim.pairFormationRng,
                    gp1Name + " and " + gp2Name + " are grandparents now — their daughter " + mother.firstName + "'s baby " + baby.firstName + " has joined the family, three generations under one roof.",
                    "The household has a grandchild: " + baby.firstName + ", born to " + mother.firstName + ", who grew up under this roof herself.",
                    gp1Name + " held " + baby.firstName + " for the first time today — a grandchild, born to " + mother.firstName + ", the child this household raised.")));
            return;
        }
    }

    /** Warm free pairs grow closer by working side by side. */
    private void nudgePairings(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Person> free = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || !Development.isAdult(p) || p.exiled) continue;
            if (!freeToPair(sim, p)) continue;
            free.add(p);
        }
        for (Person a : free) {
            for (Person b : free) {
                if (a.id >= b.id) continue;
                double ab = a.affinityTo(b.id);
                double ba = b.affinityTo(a.id);
                if (ab < NUDGE_MIN_AFFINITY || ab >= NUDGE_MAX_AFFINITY) continue;
                if (ba < NUDGE_MIN_AFFINITY || ba >= NUDGE_MAX_AFFINITY) continue;
                String key = a.id + "-" + b.id;
                Long last = lastNudgeMinute.get(key);
                if (last != null && now - last < NUDGE_COOLDOWN_DAYS * Sim.DAY_MINUTES) continue;
                if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) continue;
                if (!sim.pairFormationRng.chance(NUDGE_DAILY_P)) continue;
                lastNudgeMinute.put(key, now);
                pairingsNudged++;
                a.changeAffinity(b.id, NUDGE_AFFINITY);
                b.changeAffinity(a.id, NUDGE_AFFINITY);
                a.changeTrust(b.id, NUDGE_TRUST);
                b.changeTrust(a.id, NUDGE_TRUST);
                sim.log(now, EventLog.SOCIAL, a.id, dayTag(sim, Phrasing.pick(sim, sim.pairFormationRng,
                        a.firstName + " and " + b.firstName + " have taken to working side by side — mending nets together, carrying water together — and the camp has noticed.",
                        a.firstName + " keeps finding reasons to be where " + b.firstName + " is, and " + b.firstName + " does not seem to mind.",
                        "Something is warming between " + a.firstName + " and " + b.firstName + ". They talk more than they used to, and linger longer when the work is done.")));
            }
        }
    }

    // ------------------------------------------------------------ shared meals (v2.0 Phase 2b)

    /** Evening pass (18:00, beside Maturity.eveningCheck): households
     *  that are together eat together. Log-only — no food is counted,
     *  no stats change. The chance draw is the only RNG use here, and
     *  it comes from the shared-meal stream, never the pair-formation
     *  stream (see Sim.sharedMealRng). */
    public void sharedMealEvening(Sim sim) {
        for (Household h : households) {
            if (!h.active()) continue;
            if (!sim.sharedMealRng.chance(SHARED_MEAL_DAILY_P)) continue;
            sharedMeal(sim, h);
        }
    }

    /** One household's shared meal (staged entry for the probe). */
    void sharedMeal(Sim sim, Household h) {
        if (h == null || !h.active()) return;
        Person a = sim.getPerson(h.aId);
        Person b = sim.getPerson(h.bId);
        if (a == null || b == null || !a.alive || !b.alive) return;
        // v1.7.3 sleep coherence: a shared meal is a waking act.
        if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) return;
        if (a.location != b.location) return;
        // Desperate hunger is a needs-first moment, not a shared meal.
        if (a.body.hunger < 25 || b.body.hunger < 25) return;
        sharedMeals++;
        StringBuilder kids = new StringBuilder();
        for (int cid : h.children) {
            Person c = sim.getPerson(cid);
            if (c != null && c.alive && c.location == a.location) {
                if (kids.length() > 0) kids.append(", ");
                kids.append(c.firstName);
            }
        }
        String placeName = placeName(a.location);
        String withKids = kids.length() == 0 ? "" : ", with " + kids + " beside them";
        // v2.0 Phase 2b: the meal line is DAILY, not SOCIAL — Research7's
        // routine summary counts SOCIAL lines per day ("N long talks"),
        // and a meal line every evening inflated that count and shifted
        // the colony's trajectory (longpairs dusk check 20 vs 11 became
        // 4 vs 13). A shared meal is a day's event, not a talk.
        sim.log(sim.elapsedMinutes, EventLog.DAILY, a.id, dayTag(sim, Phrasing.pick(sim, sim.sharedMealRng,
                a.firstName + " and " + b.firstName + " shared their evening meal at " + placeName + withKids + " — the household eating together, as a household does.",
                "At " + placeName + ", " + a.firstName + " and " + b.firstName + " ate together" + withKids + ", passing food back and forth and talking about the day.",
                a.firstName + " and " + b.firstName + " sat down to eat at " + placeName + withKids + ". It is a small thing, and it is the household.")));
    }

    /** Short place name for a log line (same wording as DarkDeeds). */
    private static String placeName(Types.Place place) {
        switch (place) {
            case BEACH: return "the beach";
            case JUNGLE: return "the jungle";
            case STREAM: return "the stream";
            case SPRING: return "the spring";
            case CAVE: return "the cave";
            case HILLTOP: return "the hilltop";
            case CLIFFS: return "the cliffs";
            case COVE: return "the hidden cove";
            case CRATER: return "the crater";
            case FAR_BEACH: return "the far beach";
            case MANGROVE: return "the mangrove";
            case VALLEY: return "the valley";
            case OLD_SETTLEMENT: return "the old settlement";
            case FALLS: return "the falls";
            case SIGNAL_POINT: return "the signal point";
            case DEEP_JUNGLE: return "the deep jungle";
            default: return "the camp";
        }
    }

    // ------------------------------------------------------------ staged entries (probes)

    /**
     * Force a pairing right now (probe use): set the mutual partnerIds
     * and form the household at once.
     */
    public Household forcePair(Sim sim, Person a, Person b) {
        if (a == null || b == null || !a.alive || !b.alive) return null;
        a.partnerId = b.id;
        b.partnerId = a.id;
        Household h = new Household(nextHouseholdId++, a.id, b.id, sim.elapsedMinutes);
        households.add(h);
        householdsFormed++;
        return h;
    }

    // ------------------------------------------------------------ person page / front

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        Household h = householdOf(sim, p);
        if (h != null) {
            Person other = sim.getPerson(h.aId == p.id ? h.bId : h.aId);
            sb.append("Shares a household with ").append(other == null ? "someone" : other.firstName)
                    .append(" since day ").append(h.formedMinute / Sim.DAY_MINUTES + 1).append(". ");
            if (h.marriedMinute >= 0) sb.append("Married. ");
            if (!h.children.isEmpty()) {
                sb.append(h.children.size()).append(h.children.size() == 1 ? " child" : " children")
                        .append(" born into the household. ");
            }
            // v2.0 Phase 2b: extended families.
            if (!h.grandchildren.isEmpty()) {
                sb.append(h.grandchildren.size()).append(h.grandchildren.size() == 1 ? " grandchild" : " grandchildren")
                        .append(" — the household's own children have children of their own. ");
            }
        } else {
            for (Household old : households) {
                if (!old.active() && (old.aId == p.id || old.bId == p.id)
                        && old.endedMinute >= 0
                        && sim.elapsedMinutes - old.endedMinute < 365L * Sim.DAY_MINUTES) {
                    sb.append("Widowed — the household ended day ")
                            .append(old.endedMinute / Sim.DAY_MINUTES + 1).append(". ");
                    break;
                }
            }
        }
        return sb.toString().trim();
    }

    /** Front-page line about pair formation — never empty. */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        int active = activeHouseholds();
        if (active == 0 && households.isEmpty()) {
            sb.append("No household has formed yet — the camp still lives as single people under shared roofs. ");
        } else {
            sb.append(active).append(active == 1 ? " household" : " households")
                    .append(" stand").append(active == 1 ? "s" : "").append(", ");
            sb.append(childrenBornInHouseholds).append(childrenBornInHouseholds == 1 ? " child" : " children")
                    .append(" born into households");
            // v2.0 Phase 2b: extended families.
            if (grandchildrenBorn > 0) {
                sb.append(", ").append(grandchildrenBorn).append(grandchildrenBorn == 1 ? " grandchild" : " grandchildren");
            }
            int gen2 = secondGenAdults(sim);
            if (gen2 > 0) {
                sb.append(", and ").append(gen2).append(gen2 == 1 ? " island-born adult" : " island-born adults")
                        .append(" have come of age");
            }
            sb.append(". ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> hs = new ArrayList<>();
        for (Household h : households) hs.add(h.toJson());
        m.put("households", hs);
        m.put("nextHouseholdId", nextHouseholdId);
        List<Object> kc = new ArrayList<>(knownChildIds);
        m.put("knownChildIds", kc);
        Map<String, Object> nud = new HashMap<>();
        for (Map.Entry<String, Long> e : lastNudgeMinute.entrySet()) nud.put(e.getKey(), e.getValue());
        m.put("lastNudgeMinute", nud);
        m.put("householdsFormed", householdsFormed);
        m.put("householdsEnded", householdsEnded);
        m.put("childrenBornInHouseholds", childrenBornInHouseholds);
        m.put("pairingsNudged", pairingsNudged);
        m.put("marriagesInHouseholds", marriagesInHouseholds);
        // v2.0 Phase 2b: absent in older saves.
        m.put("grandchildrenBorn", grandchildrenBorn);
        m.put("sharedMeals", sharedMeals);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        households.clear();
        for (Object o : Json.list(m, "households")) {
            if (o instanceof Map) households.add(Household.fromJson((Map<String, Object>) o));
        }
        nextHouseholdId = Json.integer(m, "nextHouseholdId", 0);
        if (nextHouseholdId == 0) {
            for (Household h : households) nextHouseholdId = Math.max(nextHouseholdId, h.id + 1);
        }
        knownChildIds.clear();
        for (Object o : Json.list(m, "knownChildIds")) {
            if (o instanceof Number) knownChildIds.add(((Number) o).intValue());
        }
        lastNudgeMinute.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "lastNudgeMinute").entrySet()) {
            if (e.getValue() instanceof Number) {
                lastNudgeMinute.put(e.getKey(), ((Number) e.getValue()).longValue());
            }
        }
        householdsFormed = Json.integer(m, "householdsFormed", 0);
        householdsEnded = Json.integer(m, "householdsEnded", 0);
        childrenBornInHouseholds = Json.integer(m, "childrenBornInHouseholds", 0);
        pairingsNudged = Json.integer(m, "pairingsNudged", 0);
        marriagesInHouseholds = Json.integer(m, "marriagesInHouseholds", 0);
        // v2.0 Phase 2b: absent in older saves.
        grandchildrenBorn = Json.integer(m, "grandchildrenBorn", 0);
        sharedMeals = Json.integer(m, "sharedMeals", 0);
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8 group 3 — Other people arriving.
 *
 * <p>Spec: DESIGN.md "## v1.8 — design", section G3. Five ways new
 * people reach the island, each a real event with real people:
 *
 * <ul>
 *   <li>Shipwreck survivors — a wreck washes up, 1-4 survivors,
 *       injured, needing care. They join the camp for good.</li>
 *   <li>Fishing boat — a crew that trades (fish for fruit) and leaves
 *       the next day — or one of them stays.</li>
 *   <li>Research vessel — scientists who anchor, study the island for
 *       a few days, share a little knowledge, and sail on. If the camp
 *       has a signal and no rescue has come for years, they offer
 *       rescue too.</li>
 *   <li>Missionary — one person who stays, bringing faith, books, and
 *       a choice: those who listen find their faith steadied, those
 *       who do not are left alone.</li>
 *   <li>Navy patrol — a ship that can take people home: the rescue.
 *       It only ever comes when the camp has a signal (a burning
 *       signal fire, or SOS kept clear in the sand) and at most once
 *       per several years.</li>
 * </ul>
 *
 * <p>First-contact disease and quarantine: newcomers can arrive ill
 * (a real {@code ILLNESS} body condition). A visibly ill newcomer is
 * quarantined on arrival — kept apart at the cove, eating separately,
 * for fourteen days. Quarantine is a real state with a real effect:
 * this class runs its own first-contact spread pass each day, and a
 * quarantined source spreads at roughly one seventh the rate of one
 * mixing freely with the camp (measured in ProbeV18Arrivals).
 *
 * <p>Hook gap (reported, not worked around silently): the shared
 * {@link Disease} exposure path ({@code Disease.expose} /
 * {@code infect}) rolls on {@code sim.rng}, so wiring newcomers
 * through it would break the dedicated-stream rule for this group.
 * First-contact illness therefore lives as a real body condition on
 * the newcomer (the same condition the engine's own illness/death
 * machinery progresses) plus this class's own spread pass, both
 * drawing only on {@code sim.arrivalsRng}. If a future pass gives
 * Disease a per-source RNG, the newcomer illness should move onto it.
 *
 * <p>Rescue and the choice: when a rescue ship arrives, EACH living
 * adult decides — by homesickness, attachments (a living partner or
 * children on the island), faith, will to live, hope, and whether the
 * island is the only home they have ever known (island-born) or a
 * place they only lately reached. Babies and children leave with
 * their mother if she goes, and stay if she stays. Those who leave
 * DEPART permanently through {@link Sim#depart} — alive flag off,
 * {@code departed} set, death cause null, record kept in
 * {@code Sim.people} forever, never deleted. Those who stay keep the
 * sim going. If everyone leaves, the island keeps simulating: the
 * daily tick still runs, and strangers can still arrive on an empty
 * island.
 *
 * <p>All chance rolls flow through {@code sim.arrivalsRng}, never
 * {@code sim.rng}. All text goes through {@link Phrasing} variant
 * pools + {@link Sim#log}, so the uniqueness guard applies. The tick
 * runs at 09:00 from {@code Sim.daytimeDaily()}; every
 * person-attributed line is written for someone awake (newcomers
 * arrive awake; camp-level lines carry person id -1; HEALTH lines
 * are sleep-compatible by the engine's own rule).
 */
public final class Arrivals {

    // ------------------------------------------------------------ kinds

    /** Scheduled-kind tokens for {@link #forceArrival}. */
    public static final String KIND_SHIPWRECK = "shipwreck";
    public static final String KIND_FISHING = "fishing";
    public static final String KIND_RESEARCH = "research";
    public static final String KIND_MISSIONARY = "missionary";
    public static final String KIND_PATROL = "patrol";

    /** Days a quarantined newcomer is kept apart. */
    public static final int QUARANTINE_DAYS = 14;
    /** Years between rescue offers, at minimum. */
    public static final int RESCUE_COOLDOWN_YEARS = 3;
    /** Earliest day a rescue can ever be offered: no rescue in the
     *  first eighteen months, then at most once per several years. */
    public static final int RESCUE_EARLIEST_DAY = 540;
    /** Daily spread chance from an ill newcomer mixing with camp. */
    public static final double SPREAD_FREE = 0.02;
    /** Daily spread chance from a quarantined ill newcomer. */
    public static final double SPREAD_QUARANTINED = 0.003;

    // ------------------------------------------------------------ name pools

    private static final String[] SHIPWRECK_NAMES = {
        "Ana", "Petr", "Ines", "Yusuf", "Lena", "Omar", "Nadia", "Felix",
        "Priya", "Emeka", "Hana", "Dario", "Selma", "Tomasz"
    };
    private static final String[] SHIPWRECK_LAST = {
        "Kovac", "Diallo", "Reyes", "Novak", "Haddad", "Okafor", "Lind",
        "Costa", "Marsh", "Voss"
    };
    private static final String[] FISHING_NAMES = {
        "Beto", "Luz", "Cato", "Mira", "Jonah", "Sef", "Tala", "Rafi",
        "Niko", "Dara", "Ezra", "Pell"
    };
    private static final String[] FISHING_LAST = {
        "Barros", "Kline", "Vega", "Nash", "Ivers", "Duarte", "Frost", "Quill"
    };
    private static final String[] RESEARCH_NAMES = {
        "Iris", "Noam", "Celia", "Viktor", "Aya", "Silas", "Maren", "Otto",
        "Lena", "Ruth", "Emil", "Tessa"
    };
    private static final String[] RESEARCH_LAST = {
        "Field", "Lark", "Boone", "Marsh", "Voss", "Quill", "Hart", "Wren"
    };
    private static final String[] MISSIONARY_NAMES = {
        "Abel", "Ruth", "Elias", "Miriam", "Silas", "Naomi", "Amos", "Lydia"
    };
    private static final String[] MISSIONARY_LAST = {
        "Mercer", "Aldous", "Cross", "Field", "Boone", "Hart"
    };

    // ------------------------------------------------------------ state

    /** Diagnostic counters (persisted). */
    public int survivorsArrived;
    public int tradersArrived;
    public int researchersArrived;
    public int missionariesArrived;
    public int patrolsArrived;
    public int rescuesOffered;
    public int peopleDeparted;

    /** Day number the next arrival is scheduled (-1 = not scheduled yet). */
    public long nextArrivalDay = -1;
    /** Day number of the last arrival event (-10000 = none yet). */
    public long lastArrivalDay = -10000;
    /** Day number of the last rescue offer (-10000 = none yet). */
    public long lastRescueDay = -10000;
    /** Arrival events so far (any kind). */
    public int arrivalEvents;
    /** Kind of the last arrival event ("" = none yet). */
    public String lastArrivalKind = "";
    /** Ship of the last rescue offer ("" = none yet). */
    public String lastRescueShip = "";
    /** Trades completed with fishing crews. */
    public int tradesDone;
    /** Fish meals traded in / fruit meals traded out. */
    public int mealsTradedIn;
    public int mealsTradedOut;
    /** Visitors who have sailed on again. */
    public int visitorsDeparted;
    /** People ever quarantined / quarantine releases so far. */
    public int quarantinedTotal;
    public int quarantineReleases;
    /** Secondary first-contact cases (all sources / quarantined sources). */
    public int secondaryCases;
    public int quarantineSecondaryCases;
    /** Rescue decisions, cumulative: stayed / left. */
    public int rescueStayers;
    public int rescueLeavers;

    /** Person ids of everyone who arrived through this group. */
    public final List<Integer> arrivalIds = new ArrayList<>();
    /** Person ids of everyone who left on a rescue ship. */
    public final List<Integer> departedIds = new ArrayList<>();
    /** People currently quarantined. */
    public final List<Quarantine> quarantined = new ArrayList<>();
    /** Visitors currently on the island (traders, researchers). */
    public final List<Visit> visitors = new ArrayList<>();

    /** One quarantine: who, and the sim minute it ends. */
    public static final class Quarantine {
        public int personId;
        public long untilMinute;

        public Quarantine(int personId, long untilMinute) {
            this.personId = personId;
            this.untilMinute = untilMinute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("person", personId);
            m.put("until", untilMinute);
            return m;
        }

        public static Quarantine fromJson(Map<String, Object> m) {
            return new Quarantine(Json.integer(m, "person", -1), Json.lng(m, "until", 0));
        }
    }

    /** One visitor: who, the sim minute they sail on, and what kind. */
    public static final class Visit {
        public int personId;
        public long leaveMinute;
        public String kind = "trader";

        public Visit(int personId, long leaveMinute, String kind) {
            this.personId = personId;
            this.leaveMinute = leaveMinute;
            this.kind = kind;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("person", personId);
            m.put("leave", leaveMinute);
            m.put("kind", kind);
            return m;
        }

        public static Visit fromJson(Map<String, Object> m) {
            return new Visit(Json.integer(m, "person", -1), Json.lng(m, "leave", 0),
                    Json.str(m, "kind", "trader"));
        }
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at 09:00 (daytime content). Runs even on an empty
     *  island: strangers can still arrive after everyone has left. */
    public void tickDaily(Sim sim) {
        releaseQuarantines(sim);
        departVisitors(sim);
        quarantineSpread(sim);
        maybeArrival(sim);
    }

    /** Hourly: nothing — arrivals, quarantine and visitors are daily. */
    public void tickHourly(Sim sim) {
    }

    // ------------------------------------------------------------ scheduling

    private void maybeArrival(Sim sim) {
        long day = sim.dayNumber();
        if (nextArrivalDay < 0) {
            // First arrival: near the end of year one. The first year
            // the camp is small and the sea is big — and, measured (see
            // the v1.7.5 seed-555 lesson), extra mouths arriving early
            // tip knife-edge colonies into famine wipes: on seed 42 a
            // day-150 shipwreck left 5 founders and the scheduled
            // mid-year one left none, while the same wreck on day 330
            // left all 6; on seed 555 a missionary on day 330 wiped a
            // colony whose famine cliff falls on day 347, while the
            // same missionary on day 350 did not. The first stranger
            // comes late, when the camp has had a year to stand up.
            nextArrivalDay = day + 1460 + sim.arrivalsRng.nextInt(1461); // v2.0 (Pedro 2026-12-09, "much more rare"): first strangers 4-8 years in
            return;
        }
        if (day < nextArrivalDay) return;
        double roll = sim.arrivalsRng.nextDouble();
        String kind;
        if (roll < 0.35) kind = KIND_SHIPWRECK;
        else if (roll < 0.65) kind = KIND_FISHING;
        else if (roll < 0.80) kind = KIND_RESEARCH;
        else if (roll < 0.92) kind = KIND_MISSIONARY;
        else kind = KIND_PATROL;
        if (KIND_PATROL.equals(kind) && !rescueAvailable(sim)) {
            // A patrol only ever comes when it can rescue; without a
            // signal, or too soon after the last rescue, a fishing boat
            // comes instead.
            kind = KIND_FISHING;
        }
        forceArrival(sim, kind);
        lastArrivalDay = day;
        // Next arrival: eight months to well over a year away. Arrivals
        // are extra mouths, so they stay sparse by design.
        nextArrivalDay = day + 2190 + sim.arrivalsRng.nextInt(2191); // v2.0: 6-12 years apart (was 8-16 months)
    }

    /** True when the camp has a signal a ship could see: a burning
     *  signal fire, or SOS kept clear in the sand. */
    public static boolean signalPresent(Sim sim) {
        if (sim.escape.signalBuilt && sim.escape.signalFireLit) return true;
        return sim.escape.sosBuilt && sim.escape.sosCondition > 50;
    }

    /** True when a rescue may be offered now: a signal, day 180+, and
     *  no rescue in the last three years. */
    public static boolean rescueAvailable(Sim sim) {
        if (!signalPresent(sim)) return false;
        if (sim.dayNumber() < RESCUE_EARLIEST_DAY) return false;
        return sim.dayNumber() - lastRescueDayStatic(sim) >= RESCUE_COOLDOWN_YEARS * 365L;
    }

    private static long lastRescueDayStatic(Sim sim) {
        return sim.arrivals.lastRescueDay;
    }

    // ------------------------------------------------------------ arrivals

    /** Stage one arrival event of the given kind, now. Public so the
     *  probe can force each kind (cf. Escape.triggerVesselForTest). */
    public void forceArrival(Sim sim, String kind) {
        if (KIND_SHIPWRECK.equals(kind)) arriveShipwreck(sim);
        else if (KIND_FISHING.equals(kind)) arriveFishing(sim);
        else if (KIND_RESEARCH.equals(kind)) arriveResearch(sim);
        else if (KIND_MISSIONARY.equals(kind)) arriveMissionary(sim);
        else if (KIND_PATROL.equals(kind)) arrivePatrol(sim);
        else arriveShipwreck(sim);
        arrivalEvents++;
        lastArrivalKind = kind;
    }

    /** A wreck washes up: 1-4 survivors, injured, needing care. They
     *  join the camp for good. */
    private void arriveShipwreck(Sim sim) {
        long now = sim.elapsedMinutes;
        int count = 1 + sim.arrivalsRng.nextInt(4);
        List<Person> survivors = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String first = pickName(sim, SHIPWRECK_NAMES);
            String last = pickLast(sim, SHIPWRECK_LAST);
            boolean female = sim.arrivalsRng.chance(0.5);
            int age = 18 + sim.arrivalsRng.nextInt(43);
            Person p = makeNewcomer(sim, first, last, age, female,
                    "shipwreck survivor",
                    "Survived a wreck at sea and washed ashore.",
                    20 + sim.arrivalsRng.nextInt(40));
            injure(sim, p, now);
            if (sim.arrivalsRng.chance(0.25)) {
                makeIll(sim, p, now, "sick from the wreck — fever and cramps");
                quarantine(sim, p, QUARANTINE_DAYS);
            }
            survivors.add(p);
            survivorsArrived++;
        }
        // The wreck itself leaves a little salvage on the beach.
        sim.island.salvageMealsLeft += 4;
        Person first = survivors.get(0);
        for (Person p : sim.people) {
            if (p.alive && p.id != first.id) p.mind.hope = Mind.clamp(p.mind.hope + 2);
        }
        String names = namesList(survivors);
        sim.log(now, EventLog.DISCOVERY, first.id, Phrasing.pick(sim, sim.arrivalsRng,
                "A wreck came ashore in the night, and " + names + " crawled out of it alive — hurt, soaked, and shivering. The camp took " + (count == 1 ? Phrasing.obj(first) : "them") + " in.",
                "The sea gave the island new people today: " + names + ", from a boat that broke up on the reef. " + (count == 1 ? Phrasing.subjCap(first) + " is" : "They are") + " injured, and lucky to be alive.",
                "There was a wreck on the beach this morning, and survivors in it — " + names + ". They had been at sea for days, and they did not think anyone would ever find them.",
                "A broken boat washed up with " + names + " still in it. The camp carried " + (count == 1 ? Phrasing.obj(first) : "them") + " up the beach and sat " + (count == 1 ? Phrasing.obj(first) : "them") + " by the fire.",
                "The tide brought a wreck, and the wreck brought " + names + ". " + (count == 1 ? Phrasing.subjCap(first) + " is" : "They are") + " cut and bruised and half-drowned, and alive.",
                "Someone found " + names + " on the beach at dawn, beside a boat that will never sail again. The camp has " + count + " more mouth" + (count == 1 ? "" : "s") + " now, and " + count + " more hands.",
                "A wreck, and people in it: " + names + ". They had lost their boat, their food, and nearly their lives, and they wept when they saw the fire.",
                "The sea threw a boat onto the rocks, and " + names + " walked out of the surf. Hurt, hungry, and here — the island has new people."));
    }

    /** A fishing crew anchors off the beach: they trade fish for
     *  fruit, stay the night, and sail on — unless one of them stays. */
    private void arriveFishing(Sim sim) {
        long now = sim.elapsedMinutes;
        int count = 2 + sim.arrivalsRng.nextInt(2);
        List<Person> crew = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String first = pickName(sim, FISHING_NAMES);
            String last = pickLast(sim, FISHING_LAST);
            boolean female = sim.arrivalsRng.chance(0.5);
            int age = 20 + sim.arrivalsRng.nextInt(36);
            Person p = makeNewcomer(sim, first, last, age, female,
                    "fisher from a passing boat",
                    "Fishes these waters from a boat, and trades along the coast.",
                    30 + sim.arrivalsRng.nextInt(40));
            p.skills[Types.Skill.FISHING.ordinal()] = Math.max(
                    p.skills[Types.Skill.FISHING.ordinal()], 20 + sim.arrivalsRng.nextInt(30));
            if (sim.arrivalsRng.chance(0.15)) {
                makeIll(sim, p, now, "sick from the open boat — feverish and coughing");
                quarantine(sim, p, QUARANTINE_DAYS);
            }
            crew.add(p);
            tradersArrived++;
        }
        // The trade: fish in, fruit out (only what the camp can spare).
        int fishIn = 2 + sim.arrivalsRng.nextInt(3);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_RAW, fishIn,
                now + 2L * Sim.DAY_MINUTES));
        int fruitOut = takeFruit(sim, 2);
        tradesDone++;
        mealsTradedIn += fishIn;
        mealsTradedOut += fruitOut;
        // One of the crew may stay; the rest sail on tomorrow.
        Person stayer = null;
        if (sim.arrivalsRng.chance(0.25)) stayer = crew.get(sim.arrivalsRng.nextInt(crew.size()));
        for (Person p : crew) {
            if (p != stayer) {
                visitors.add(new Visit(p.id, now + Sim.DAY_MINUTES, "trader"));
            }
        }
        Person first = crew.get(0);
        String names = namesList(crew);
        sim.log(now, EventLog.FOOD, first.id, Phrasing.pick(sim, sim.arrivalsRng,
                "A fishing boat anchored off the beach today — " + names + ". They traded " + fishIn + " meals of fresh fish for " + fruitOut + " meals of fruit, and stayed the night.",
                "Fishers came in from the sea: " + names + ", with a boat full of fish. The camp traded fruit for " + fishIn + " meals of it, and everyone ate well tonight.",
                "A boat full of fishers put in today — " + names + ". They had fish to trade and stories to tell, and they took " + fruitOut + " meals of fruit away with them.",
                "The camp traded with passing fishers today: " + fishIn + " meals of fish came ashore, and " + fruitOut + " meals of fruit went out in the boat. " + names + " sail on tomorrow.",
                "Fishers from up the coast anchored off the beach — " + names + ". Good fish, a fair trade, and a night of talk around the fire.",
                "A fishing boat came in, and the camp has fish tonight: " + names + " traded " + fishIn + " meals of it for fruit, and will be gone by morning.",
                "The sea brought traders today — " + names + ", fishers with a boatload of catch. They left with fruit, and the camp kept the fish.",
                "Passing fishers put ashore: " + names + ". They swapped " + fishIn + " meals of fish for what fruit the camp could spare, and shared the evening meal."));
        if (stayer != null) {
            sim.log(now, EventLog.SOCIAL, stayer.id, Phrasing.pick(sim, sim.arrivalsRng,
                    stayer.firstName + " is not sailing on with the fishing boat. " + Phrasing.subjCap(stayer) + " asked to stay, and the camp said yes.",
                    "One of the fishers is staying: " + stayer.firstName + ", who has had enough of the open boat and wants a life on land.",
                    stayer.firstName + " watched the fishing boat go and did not go with it. The island is home now, or the start of one."));
        }
    }

    /** Scientists anchor to study the island for a few days, share a
     *  little knowledge, and sail on. If the camp has a signal and no
     *  rescue has come for years, they offer rescue too. */
    private void arriveResearch(Sim sim) {
        long now = sim.elapsedMinutes;
        int stayDays = 2 + sim.arrivalsRng.nextInt(3);
        List<Person> crew = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            String first = pickName(sim, RESEARCH_NAMES);
            String last = pickLast(sim, RESEARCH_LAST);
            boolean female = sim.arrivalsRng.chance(0.5);
            int age = 25 + sim.arrivalsRng.nextInt(36);
            Person p = makeNewcomer(sim, first, last, age, female,
                    "scientist from a research vessel",
                    "Studies islands, birds, and the sea, from a small research boat.",
                    15 + sim.arrivalsRng.nextInt(30));
            p.skills[Types.Skill.PLANT_KNOWLEDGE.ordinal()] = 15 + sim.arrivalsRng.nextInt(20);
            p.skills[Types.Skill.TEACHING.ordinal()] = 10 + sim.arrivalsRng.nextInt(15);
            if (sim.arrivalsRng.chance(0.10)) {
                makeIll(sim, p, now, "sick from shipboard fever");
                quarantine(sim, p, QUARANTINE_DAYS);
            }
            visitors.add(new Visit(p.id, now + (long) stayDays * Sim.DAY_MINUTES, "researcher"));
            crew.add(p);
            researchersArrived++;
        }
        // They share a little of what they know with one awake adult.
        Person learner = randomAwakeAdult(sim);
        if (learner != null) {
            learner.practice(Types.Skill.PLANT_KNOWLEDGE, 1.0, now);
            learner.mind.remember("What the scientists taught me about the plants here.");
        }
        Person first = crew.get(0);
        String names = namesList(crew);
        sim.log(now, EventLog.DISCOVERY, first.id, Phrasing.pick(sim, sim.arrivalsRng,
                "A research vessel anchored off the island today — " + names + ", scientists, here to study the birds and the plants. They will stay " + stayDays + " days.",
                "Scientists came ashore today: " + names + ", from a research boat. They measure things, write things down, and ask a hundred questions.",
                "A small white boat anchored in the cove — researchers, " + names + ". They study the island for a few days, and they are glad to talk about what they find.",
                "The camp has visitors with notebooks: " + names + ", scientists studying the island. They stay " + stayDays + " days, and they share what they know.",
                "A research boat put in today, with " + names + " aboard. They count birds, press leaves, and want to know everything about how the camp lives.",
                "Scientists are on the island: " + names + ". They came to study the place, and they are staying long enough to learn its name for every plant.",
                "A vessel full of scientists anchored off the beach — " + names + ". They ask about the water, the soil, and the seasons, and they write it all down.",
                "Researchers came ashore today — " + names + ". They study islands for a living, and this one, they say, is worth studying."));
        if (rescueAvailable(sim)) offerRescue(sim, "research vessel");
    }

    /** A missionary lands, alone, with books — and stays. Those who
     *  listen find their faith steadied; those who do not are left
     *  alone. That is the choice. */
    private void arriveMissionary(Sim sim) {
        long now = sim.elapsedMinutes;
        String first = pickName(sim, MISSIONARY_NAMES);
        String last = pickLast(sim, MISSIONARY_LAST);
        boolean female = sim.arrivalsRng.chance(0.5);
        int age = 30 + sim.arrivalsRng.nextInt(41);
        Person p = makeNewcomer(sim, first, last, age, female,
                "missionary",
                "Came to the island with books, and a faith to share.",
                10 + sim.arrivalsRng.nextInt(25));
        p.skills[Types.Skill.TEACHING.ordinal()] = 20 + sim.arrivalsRng.nextInt(15);
        p.skills[Types.Skill.LEADERSHIP.ordinal()] = 15 + sim.arrivalsRng.nextInt(10);
        p.mind.personality.faith = 85;
        missionariesArrived++;
        if (sim.arrivalsRng.chance(0.10)) {
            makeIll(sim, p, now, "sick from the voyage — feverish and weak");
            quarantine(sim, p, QUARANTINE_DAYS);
        }
        int listeners = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            if (q.mind.personality.faith >= 40) {
                q.mind.personality.faith = Body.clamp(q.mind.personality.faith + 5, 0, 100);
                q.mind.hope = Mind.clamp(q.mind.hope + 2);
                listeners++;
            }
        }
        sim.log(now, EventLog.SOCIAL, p.id, Phrasing.pick(sim, sim.arrivalsRng,
                first + " came ashore alone, with a bag of books and a faith to share. " + (listeners == 0 ? "Nobody listened yet." : listeners + " of the camp listened, and found something steady in it."),
                "A missionary landed today: " + first + ", carrying books and a quiet certainty. " + Phrasing.subjCap(p) + " reads aloud in the evenings, for whoever wants to hear.",
                first + " arrived with books — psalms, stories, and a prayer book — and asked for nothing but a place to sit. " + (listeners == 0 ? "The camp is polite, and wary." : listeners + " listened, and the evenings are different now."),
                "The island has a missionary now: " + first + ". " + Phrasing.subjCap(p) + " brought books, and a faith " + Phrasing.subj(p) + " is glad to share with anyone who asks.",
                first + " came in a small boat, alone, with books wrapped in oilcloth. " + Phrasing.subjCap(p) + " teaches those who want to learn, and leaves the rest in peace.",
                "A lone missionary put ashore today — " + first + ". " + Phrasing.subjCap(p) + " has books to lend and a faith to offer, and no hurry about either.",
                first + " is here to stay, with a bag of books and a steady faith. Some of the camp listens in the evenings; some of it does not, and that is allowed.",
                "The missionary " + first + " came ashore with books and a blessing, and asked to stay. The camp made room — and those who wanted to hear, heard."));
    }

    /** A navy patrol ship stands off the island — the rescue. It only
     *  ever arrives when a rescue can be offered (see maybeArrival). */
    private void arrivePatrol(Sim sim) {
        patrolsArrived++;
        if (!offerRescue(sim, "navy patrol ship")) {
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim, sim.arrivalsRng,
                    "A navy patrol ship stood off the island today, close enough to see the signal fire — but there was nobody left on the beach to wave it in.",
                    "A grey patrol ship passed close by the island and slowed, as if looking. The island was empty, and the ship went on.",
                    "A patrol ship came near enough to count the shelters, and then it was gone. There was no one here to be rescued."));
        }
    }

    // ------------------------------------------------------------ rescue

    /** Offer rescue aboard the named ship. Each living adult decides;
     *  children follow their mother. Returns false when there was
     *  nobody alive to offer it to. */
    public boolean offerRescue(Sim sim, String ship) {
        long now = sim.elapsedMinutes;
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 18) adults.add(p);
        }
        if (adults.isEmpty()) return false;
        rescuesOffered++;
        lastRescueDay = sim.dayNumber();
        lastRescueShip = ship;
        sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pick(sim, sim.arrivalsRng,
                "A ship is standing off the island — a " + ship + " — and it has come to take people home. The crew is waiting on the beach for an answer.",
                "Rescue, at last, or something like it: a " + ship + " anchored off the island, and its boat is coming ashore. Whoever wants to go home can go.",
                "There is a ship off the island, and it is offering rescue. A " + ship + ", with room aboard for anyone who wants to leave.",
                "A " + ship + " has come for them — the signal was seen, and the ship turned back. The boat is on the beach, and the choice is theirs.",
                "The signal worked. A " + ship + " is anchored off the island, and its crew is asking who wants to go home.",
                "A ship came, and it came to help: a " + ship + ", standing off the beach with a boat in the water. Home is an offer now, not a dream.",
                "The horizon brought a ship that stopped: a " + ship + ". Its boat is coming ashore, and anyone who wants to leave can leave.",
                "Rescue is on the beach. A " + ship + " answered the signal, and its crew is waiting to take people home."));
        List<Person> leavers = new ArrayList<>();
        List<Person> stayers = new ArrayList<>();
        // v2.0: a couple answers together. (Before, each rolled alone and
        // one would sail home while the other stood on the beach.)
        for (Person p : adults) {
            if (leavers.contains(p) || stayers.contains(p)) continue;
            Person partner = p.partnerId >= 0 ? sim.getPerson(p.partnerId) : null;
            if (partner != null && partner.alive && adults.contains(partner) && partner.partnerId == p.id) {
                double s = (leaveScore(sim, p) + leaveScore(sim, partner)) / 2;
                boolean go = s >= 80 || (s > 20 && sim.arrivalsRng.nextDouble() * 100 < s);
                (go ? leavers : stayers).add(p);
                (go ? leavers : stayers).add(partner);
                continue;
            }
            if (decidesToLeave(sim, p)) leavers.add(p);
            else stayers.add(p);
        }
        // Children follow their mother.
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears >= 18) continue;
            Person mother = sim.getPerson(p.motherId);
            if (mother != null && leavers.contains(mother)) leavers.add(p);
            else stayers.add(p);
        }
        // v2.0: nobody sails home and leaves a child alone on the beach.
        // A child with no parent staying goes with the adults who leave
        // (measured before: every adult boarded a ship and six children,
        // two to twelve years old, were left to starve).
        boolean adultLeaving = false;
        for (Person p : leavers) if (p.ageYears >= 18) { adultLeaving = true; break; }
        if (adultLeaving) {
            for (Person p : new ArrayList<>(stayers)) {
                if (p.ageYears >= 18) continue;
                Person mo = sim.getPerson(p.motherId), fa = sim.getPerson(p.fatherId);
                boolean parentStays = (mo != null && mo.alive && stayers.contains(mo))
                        || (fa != null && fa.alive && stayers.contains(fa));
                if (!parentStays) { stayers.remove(p); leavers.add(p); }
            }
        }
        String note = "boarded the " + ship + " and left the island for home";
        for (Person p : leavers) {
            Person mother = p.ageYears < 18 ? sim.getPerson(p.motherId) : null;
            String n = mother != null && mother != p && leavers.contains(mother)
                    ? "left the island with " + mother.firstName + " aboard the " + ship
                    : p.ageYears < 18 ? "left the island aboard the " + ship + ", taken along with the others"
                    : note;
            sim.depart(p, n);
            departedIds.add(p.id);
            peopleDeparted++;
        }
        rescueLeavers += leavers.size();
        rescueStayers += stayers.size();
        if (!stayers.isEmpty()) {
            String names = namesList(stayers);
            sim.log(now, EventLog.DAILY, -1, Phrasing.pick(sim, sim.arrivalsRng,
                    names + " stayed. The boat went back to the ship without " + (stayers.size() == 1 ? Phrasing.obj(stayers.get(0)) : "them") + ", and the island kept " + (stayers.size() == 1 ? Phrasing.obj(stayers.get(0)) : "them") + ".",
                    "Not everyone went. " + names + " watched the boat pull away and stayed on the beach, with the island, and with each other.",
                    names + " chose the island over home. The ship sailed on without " + (stayers.size() == 1 ? Phrasing.obj(stayers.get(0)) : "them") + ".",
                    "The rescue boat left with some and without others. " + names + " stayed — the island is home now, whatever home used to mean."));
        } else {
            sim.log(now, EventLog.DAILY, -1, Phrasing.pick(sim, sim.arrivalsRng,
                    "Everyone went. The boat went back to the ship full, and the island was empty behind it.",
                    "Nobody stayed. The last boat pulled away from the beach, and the island went quiet.",
                    "They all left, every one of them. The ship sailed on, and the island kept its fire, its shelters, and its silence.",
                    "The beach is empty now. Everyone who was here has gone home, and the island waits for whoever comes next."));
        }
        return true;
    }

    /** Would this person board the rescue ship? Scored from what the
     *  sim actually knows about them; the extremes are certain, the
     *  middle is a roll on the arrivals stream. */
    public static double leaveScore(Sim sim, Person p) {
        double s = 50;
        s += p.mind.homesickness * 0.35;
        Person partner = p.partnerId >= 0 ? sim.getPerson(p.partnerId) : null;
        if (partner != null && partner.alive) s -= 25;
        int children = 0;
        for (Person q : sim.people) {
            if (q.alive && (q.motherId == p.id || q.fatherId == p.id)) children++;
        }
        s -= 15 * Math.min(children, 2);
        if (p.motherId >= 0) s -= 20; // born on the island: it is home
        // v2.0: the longer someone has lived here, the less "home" means
        // anywhere else. Nothing for the first three years, then steadily.
        s -= Math.min(30, Math.max(0, Realism.yearsHere(sim, p) - 3) * 2.5);
        if (p.mind.personality.faith >= 70) s -= 10;
        if (p.mind.willToLive < 30) s -= 15;
        if (p.mind.hope >= 70) s += 10;
        if (sim.arrivals.arrivalIds.contains(p.id) || sim.beyondIsland.arrivals.contains(p.id)) s += 15;
        return Body.clamp(s, 0, 100);
    }

    /** Test/probe entry: force one rescue offer right now. */
    public boolean forceRescueOffer(Sim sim, String ship) {
        return offerRescue(sim, ship);
    }

    private boolean decidesToLeave(Sim sim, Person p) {
        double s = leaveScore(sim, p);
        if (s >= 80) return true;
        if (s <= 20) return false;
        return sim.arrivalsRng.nextDouble() * 100 < s;
    }

    // ------------------------------------------------------------ quarantine

    /** True while this person is quarantined. */
    public boolean isQuarantined(int personId) {
        for (Quarantine q : quarantined) if (q.personId == personId) return true;
        return false;
    }

    /** Quarantine a newcomer: kept apart at the cove, eating
     *  separately, for the given days. */
    public void quarantine(Sim sim, Person p, int days) {
        if (isQuarantined(p.id)) return;
        quarantined.add(new Quarantine(p.id, sim.elapsedMinutes + (long) days * Sim.DAY_MINUTES));
        quarantinedTotal++;
        p.location = Types.Place.COVE;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, Phrasing.pick(sim, sim.arrivalsRng,
                p.firstName + " arrived sick, so the camp keeps " + Phrasing.obj(p) + " apart at the cove, eating separately, until the sickness passes.",
                p.firstName + " is ill, and the camp is careful: " + Phrasing.subjCap(p) + " stays at the cove, away from the others, and eats alone.",
                "The camp quarantined " + p.firstName + " — sick on arrival, kept apart at the cove so the sickness does not run through camp.",
                p.firstName + " is kept away from the fire and the others until " + Phrasing.subj(p) + " is well. The cove is " + Phrasing.poss(p) + " place for now, and the food is brought to " + Phrasing.obj(p) + ".",
                p.firstName + " came ashore carrying a sickness, so the camp set " + Phrasing.obj(p) + " apart at the cove. Separate food, separate fire, separate days — until it passes.",
                "Quarantine for " + p.firstName + ": ill on arrival, kept at the cove away from the camp, eating separately, for a fortnight.",
                p.firstName + " is sick, so " + Phrasing.subj(p) + " stays at the cove, apart from the others. The camp brings food and leaves it at a distance.",
                "The camp will not risk it: " + p.firstName + " arrived ill and is quarantined at the cove, eating separately, until the fever breaks."));
    }

    private void releaseQuarantines(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Quarantine> done = new ArrayList<>();
        for (Quarantine q : quarantined) {
            if (now < q.untilMinute) continue;
            done.add(q);
            Person p = sim.getPerson(q.personId);
            if (p == null || !p.alive) continue;
            quarantineReleases++;
            p.location = Types.Place.BEACH;
            sim.log(now, EventLog.HEALTH, p.id, Phrasing.pick(sim, sim.arrivalsRng,
                    p.firstName + " is out of quarantine — well again, and back at the fire with the others.",
                    "The quarantine is over for " + p.firstName + ". " + Phrasing.subjCap(p) + " is well, and the camp has " + Phrasing.obj(p) + " back.",
                    p.firstName + " came back from the cove today, healthy, and the quarantine is done.",
                    "Fourteen days apart, and " + p.firstName + " is well enough to rejoin the camp. The cove is empty again.",
                    p.firstName + " is better, and the camp lifted the quarantine. " + Phrasing.subjCap(p) + " ate at the fire tonight, with everyone else.",
                    "The sickness passed, and so did the quarantine: " + p.firstName + " is back among the others.",
                    p.firstName + " is out of the cove and back in camp — the fever broke, and the apart-days are over.",
                    "Quarantine lifted for " + p.firstName + ". " + Phrasing.subjCap(p) + " is well, and the camp is whole again."));
        }
        quarantined.removeAll(done);
    }

    /** First-contact spread, once a day: an ill newcomer can pass the
     *  sickness to healthy adults sharing their place. A quarantined
     *  source spreads far less often — that is the point of the
     *  quarantine. Draws only on the arrivals stream. */
    private void quarantineSpread(Sim sim) {
        for (int sourceId : new ArrayList<>(arrivalIds)) {
            Person source = sim.getPerson(sourceId);
            if (source == null || !source.alive) continue;
            BodyCondition ill = illCondition(source);
            if (ill == null || ill.severity < 15) continue;
            boolean q = isQuarantined(sourceId);
            double p = q ? SPREAD_QUARANTINED : SPREAD_FREE;
            for (Person other : sim.people) {
                if (!other.alive || other.id == sourceId || other.ageYears == 0) continue;
                if (other.location != source.location) continue;
                if (illCondition(other) != null) continue;
                if (!sim.arrivalsRng.chance(p)) continue;
                other.body.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null, 25,
                        sim.elapsedMinutes, "caught from " + source.firstName));
                secondaryCases++;
                if (q) quarantineSecondaryCases++;
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, other.id, Phrasing.pick(sim, sim.arrivalsRng,
                        other.firstName + " has caught the sickness " + source.firstName + " brought ashore — fever, and aching all over.",
                        "The newcomer's sickness has spread: " + other.firstName + " is ill now, burning up with the same fever.",
                        other.firstName + " fell ill after " + source.firstName + " arrived sick. The fever went from one to the other.",
                        "First contact, and its cost: " + other.firstName + " caught what " + source.firstName + " carried ashore.",
                        other.firstName + " is sick — the same fever " + source.firstName + " brought with " + Phrasing.obj(source) + ".",
                        "The sickness moved through camp: " + other.firstName + " has it now, caught from " + source.firstName + ".",
                        other.firstName + " woke up feverish. " + source.firstName + "'s sickness has found a second person.",
                        "Another one down with the newcomer's fever: " + other.firstName + " is ill, and the camp is watching the rest."));
            }
        }
    }

    /** The person's manifested ILLNESS/FEVER condition, if any. */
    private static BodyCondition illCondition(Person p) {
        for (BodyCondition c : p.body.conditions) {
            if (c.type == Types.ConditionType.ILLNESS || c.type == Types.ConditionType.FEVER) return c;
        }
        return null;
    }

    // ------------------------------------------------------------ visitors

    /** Visitors whose day has come sail on again — a departure, not a
     *  death: alive flag off, departed set, record kept. */
    private void departVisitors(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Visit> done = new ArrayList<>();
        for (Visit v : visitors) {
            if (now < v.leaveMinute) continue;
            done.add(v);
            Person p = sim.getPerson(v.personId);
            if (p == null || !p.alive) continue;
            visitorsDeparted++;
            String note = "researcher".equals(v.kind)
                    ? "sailed on with the research vessel, their study done"
                    : "sailed on with the fishing boat, back to their own waters";
            sim.depart(p, note);
        }
        visitors.removeAll(done);
        // A visitor who died or left some other way is not a visitor now.
        visitors.removeIf(v -> {
            Person p = sim.getPerson(v.personId);
            return p == null || !p.alive;
        });
    }

    // ------------------------------------------------------------ newcomers

    /** Build a real person from an arrival: name, origin, clothes,
     *  swimming skill, a small history, and a foothold in the camp's
     *  social world. */
    private Person makeNewcomer(Sim sim, String first, String last, int age, boolean female,
                                String background, String notes, double swim) {
        Person p = new Person(sim.nextPersonId++, first, last, age, female, background, notes,
                new Mind(40 + sim.arrivalsRng.nextInt(25), 40 + sim.arrivalsRng.nextInt(25),
                        40 + sim.arrivalsRng.nextInt(25), 40 + sim.arrivalsRng.nextInt(25),
                        40 + sim.arrivalsRng.nextInt(25)));
        p.body.hunger = 55 + sim.arrivalsRng.nextInt(20);
        p.body.thirst = 55 + sim.arrivalsRng.nextInt(20);
        p.body.sleep = 45 + sim.arrivalsRng.nextInt(20);
        p.body.energy = 55 + sim.arrivalsRng.nextInt(20);
        p.mind.willToLive = 55 + sim.arrivalsRng.nextInt(25);
        p.mind.hope = 50;
        p.mind.homesickness = 50 + sim.arrivalsRng.nextInt(30);
        p.location = Types.Place.BEACH;
        p.skills[Types.Skill.SWIMMING.ordinal()] = swim;
        // lived outdoors before they came here, so they forage and fish
        // from day one instead of only eating. (Measured: a skill-0
        // newcomer is a pure drain for weeks in an economy balanced
        // for ~5 mouths, and one extra mouth tipped the marginal
        // seed-555 colony into a famine wipe; baseline outdoor skill
        // keeps them contributors, not just consumers.)
        p.skills[Types.Skill.FORAGING.ordinal()] = 10 + sim.arrivalsRng.nextInt(15);
        p.skills[Types.Skill.FISHING.ordinal()] = 5 + sim.arrivalsRng.nextInt(15);
        Clothing.seedArrivalOutfit(p);
        p.mind.remember("The day I came to this island, and found people already here.");
        sim.people.add(p);
        arrivalIds.add(p.id);
        p.cameMinute = sim.elapsedMinutes;
        // The camp takes them in: a warm welcome on both sides. A
        // stranger with no ties is the camp's least-liked person on
        // day one — and the scapegoating path (LoveGriefPower, no
        // awake gate, fires at 08:00) picks the least-liked living
        // adult and logs a waking-category line about them, asleep or
        // not. A welcome keeps a newcomer out of that seat; it also
        // reads true — the arrival lines say the camp took them in.
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id) continue;
            p.changeAffinity(q.id, 6);
            q.changeAffinity(p.id, 6);
            p.changeTrust(q.id, 3);
        }
        return p;
    }

    /** Test/probe entry: stage one ill newcomer, quarantined or not.
     *  Used to measure the quarantine effect against a control. */
    public Person stageIllNewcomer(Sim sim, boolean quarantine) {
        Person p = makeNewcomer(sim, pickName(sim, SHIPWRECK_NAMES), pickLast(sim, SHIPWRECK_LAST),
                25 + sim.arrivalsRng.nextInt(20), sim.arrivalsRng.chance(0.5),
                "shipwreck survivor", "Survived a wreck at sea and washed ashore.",
                30 + sim.arrivalsRng.nextInt(20));
        makeIll(sim, p, sim.elapsedMinutes, "sick from the wreck — fever and cramps");
        if (quarantine) quarantine(sim, p, QUARANTINE_DAYS);
        return p;
    }

    /** Give a newcomer a real illness: an ILLNESS body condition the
     *  engine's own condition machinery progresses. */
    private void makeIll(Sim sim, Person p, long now, String note) {
        p.body.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null,
                25 + sim.arrivalsRng.range(0, 15), now, note));
    }

    /** Injure a shipwreck survivor: cuts and bruises, sometimes worse. */
    private void injure(Sim sim, Person p, long now) {
        BodyPart[] parts = {BodyPart.HAND_LEFT, BodyPart.HAND_RIGHT, BodyPart.FOREARM_LEFT,
                BodyPart.FOREARM_RIGHT, BodyPart.SHIN_LEFT, BodyPart.SHIN_RIGHT,
                BodyPart.FOOT_LEFT, BodyPart.FOOT_RIGHT};
        BodyPart part = parts[sim.arrivalsRng.nextInt(parts.length)];
        Types.ConditionType type = sim.arrivalsRng.chance(0.5)
                ? Types.ConditionType.CUT : Types.ConditionType.BRUISE;
        p.body.addCondition(new BodyCondition(type, part, 20 + sim.arrivalsRng.nextInt(26), now,
                "hurt in the wreck"));
        if (sim.arrivalsRng.chance(0.25)) {
            BodyPart part2 = parts[sim.arrivalsRng.nextInt(parts.length)];
            p.body.addCondition(new BodyCondition(Types.ConditionType.SPRAIN, part2,
                    20 + sim.arrivalsRng.nextInt(20), now, "wrenched in the wreck"));
        }
        if (sim.arrivalsRng.chance(0.15)) {
            BodyPart part3 = parts[sim.arrivalsRng.nextInt(parts.length)];
            p.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, part3, 30, now,
                    "broken in the wreck"));
        }
    }

    /** Take up to `n` fruit meals out of the camp stores, for a trade. */
    private int takeFruit(Sim sim, int n) {
        int taken = 0;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (taken >= n) break;
            if (f.kind != Types.FoodKind.FRUIT || f.isSpoiled(sim.elapsedMinutes)) continue;
            double take = Math.min(f.meals, n - taken);
            f.meals -= take;
            taken += (int) take;
            if (f.meals <= 0 && f.litres <= 0) sim.island.foodStores.remove(f);
        }
        return taken;
    }

    // ------------------------------------------------------------ helpers

    /** A first name no living person already uses, from the pool. */
    private String pickName(Sim sim, String[] pool) {
        List<String> free = new ArrayList<>();
        for (String n : pool) {
            boolean used = false;
            for (Person p : sim.people) {
                if (n.equals(p.firstName)) { used = true; break; }
            }
            if (!used) free.add(n);
        }
        if (free.isEmpty()) return pool[sim.arrivalsRng.nextInt(pool.length)];
        return free.get(sim.arrivalsRng.nextInt(free.size()));
    }

    private String pickLast(Sim sim, String[] pool) {
        return pool[sim.arrivalsRng.nextInt(pool.length)];
    }

    /** "Ana, Petr and Lena" for a list of people. */
    private static String namesList(List<Person> people) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < people.size(); i++) {
            if (i > 0) sb.append(i == people.size() - 1 ? " and " : ", ");
            sb.append(people.get(i).firstName);
        }
        return sb.toString();
    }

    /** A living awake adult, or null. The camp at 09:00 is mostly
     *  awake, but the night watcher may not be. */
    private static Person randomAwakeAdult(Sim sim) {
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 18) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            awake.add(p);
        }
        if (awake.isEmpty()) return null;
        return awake.get(sim.arrivalsRng.nextInt(awake.size()));
    }

    /** Front-page line about arrivals, for the UI. */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        int total = survivorsArrived + tradersArrived + researchersArrived + missionariesArrived;
        if (total == 0 && patrolsArrived == 0) {
            sb.append("No one new has come to the island yet. ");
        } else {
            sb.append(total).append(total == 1 ? " newcomer" : " newcomers")
                    .append(" arrived by sea. ");
        }
        if (!quarantined.isEmpty()) {
            sb.append(quarantined.size()).append(quarantined.size() == 1 ? " person is" : " people are")
                    .append(" quarantined at the cove. ");
        }
        if (!visitors.isEmpty()) {
            sb.append(visitors.size()).append(visitors.size() == 1 ? " visitor is" : " visitors are")
                    .append(" on the island now. ");
        }
        if (rescuesOffered > 0) {
            sb.append(rescuesOffered).append(rescuesOffered == 1 ? " rescue" : " rescues")
                    .append(" offered; ").append(peopleDeparted).append(" left the island. ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("survivorsArrived", survivorsArrived);
        m.put("tradersArrived", tradersArrived);
        m.put("researchersArrived", researchersArrived);
        m.put("missionariesArrived", missionariesArrived);
        m.put("patrolsArrived", patrolsArrived);
        m.put("rescuesOffered", rescuesOffered);
        m.put("peopleDeparted", peopleDeparted);
        m.put("nextArrivalDay", nextArrivalDay);
        m.put("lastArrivalDay", lastArrivalDay);
        m.put("lastRescueDay", lastRescueDay);
        m.put("arrivalEvents", arrivalEvents);
        m.put("lastArrivalKind", lastArrivalKind);
        m.put("lastRescueShip", lastRescueShip);
        m.put("tradesDone", tradesDone);
        m.put("mealsTradedIn", mealsTradedIn);
        m.put("mealsTradedOut", mealsTradedOut);
        m.put("visitorsDeparted", visitorsDeparted);
        m.put("quarantinedTotal", quarantinedTotal);
        m.put("quarantineReleases", quarantineReleases);
        m.put("secondaryCases", secondaryCases);
        m.put("quarantineSecondaryCases", quarantineSecondaryCases);
        m.put("rescueStayers", rescueStayers);
        m.put("rescueLeavers", rescueLeavers);
        List<Object> aids = new ArrayList<>(arrivalIds);
        m.put("arrivalIds", aids);
        List<Object> dids = new ArrayList<>(departedIds);
        m.put("departedIds", dids);
        List<Object> qs = new ArrayList<>();
        for (Quarantine q : quarantined) qs.add(q.toJson());
        m.put("quarantined", qs);
        List<Object> vs = new ArrayList<>();
        for (Visit v : visitors) vs.add(v.toJson());
        m.put("visitors", vs);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null) return;
        survivorsArrived = Json.integer(m, "survivorsArrived", 0);
        tradersArrived = Json.integer(m, "tradersArrived", 0);
        researchersArrived = Json.integer(m, "researchersArrived", 0);
        missionariesArrived = Json.integer(m, "missionariesArrived", 0);
        patrolsArrived = Json.integer(m, "patrolsArrived", 0);
        rescuesOffered = Json.integer(m, "rescuesOffered", 0);
        peopleDeparted = Json.integer(m, "peopleDeparted", 0);
        nextArrivalDay = Json.lng(m, "nextArrivalDay", -1);
        lastArrivalDay = Json.lng(m, "lastArrivalDay", -10000);
        lastRescueDay = Json.lng(m, "lastRescueDay", -10000);
        arrivalEvents = Json.integer(m, "arrivalEvents", 0);
        lastArrivalKind = Json.str(m, "lastArrivalKind", "");
        lastRescueShip = Json.str(m, "lastRescueShip", "");
        tradesDone = Json.integer(m, "tradesDone", 0);
        mealsTradedIn = Json.integer(m, "mealsTradedIn", 0);
        mealsTradedOut = Json.integer(m, "mealsTradedOut", 0);
        visitorsDeparted = Json.integer(m, "visitorsDeparted", 0);
        quarantinedTotal = Json.integer(m, "quarantinedTotal", 0);
        quarantineReleases = Json.integer(m, "quarantineReleases", 0);
        secondaryCases = Json.integer(m, "secondaryCases", 0);
        quarantineSecondaryCases = Json.integer(m, "quarantineSecondaryCases", 0);
        rescueStayers = Json.integer(m, "rescueStayers", 0);
        rescueLeavers = Json.integer(m, "rescueLeavers", 0);
        arrivalIds.clear();
        for (Object o : Json.list(m, "arrivalIds")) {
            if (o instanceof Number) arrivalIds.add(((Number) o).intValue());
        }
        departedIds.clear();
        for (Object o : Json.list(m, "departedIds")) {
            if (o instanceof Number) departedIds.add(((Number) o).intValue());
        }
        quarantined.clear();
        for (Object o : Json.list(m, "quarantined")) {
            if (o instanceof Map) quarantined.add(Quarantine.fromJson((Map<String, Object>) o));
        }
        visitors.clear();
        for (Object o : Json.list(m, "visitors")) {
            if (o instanceof Map) visitors.add(Visit.fromJson((Map<String, Object>) o));
        }
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8 group 1 — Civilization: what happens when ten castaways stop
 * being a stranded group and start being a camp with rules, money,
 * trades, teachers, a common store, feasts, standing, and agreements
 * with the world beyond the beach.
 *
 * <ul>
 *   <li>Written laws: once the camp is stable (8+ alive and a council
 *       has met, via {@link Customs}), someone writes the first laws —
 *       a real record, 3-7 laws drawn from lived events (a death, a
 *       trial, a trade, a child born). Trials resolved by Customs are
 *       cited by law name afterwards (see {@link #lawForCharge} and
 *       {@link #citeTrials}); the citation line itself lives in
 *       {@link #citeTrial}, called from {@code Customs.resolveTrials}
 *       the moment a trial resolves (the v1.9 G3 lawForCharge hook —
 *       one line in Customs, citing only laws that already exist).</li>
 *   <li>Shell currency: shells are counted per person (beachcombing
 *       finds them); market day is weekly, a real exchange — a meal
 *       from the seller's personal store, or a tool the seller owns,
 *       for shells — recorded in the relationship store (gratitude
 *       and debt move the way {@link Customs} records a trade) and
 *       priced by scarcity (a scarce meal costs more shells).</li>
 *   <li>Guilds/specialization: when someone's skill passes 25 they
 *       become the camp's named specialist ("the fisher", "the
 *       builder"); an apprentice learns faster from a specialist than
 *       alone.</li>
 *   <li>School: children are taught as a group by the most skilled
 *       adult; a group lesson gains more than EndsOfLife's one-to-one
 *       teaching (0.8 vs 0.4).</li>
 *   <li>Taxes/tribute: once a council exists, a small share of the
 *       camp's surplus food is levied into a common store, and the
 *       common store feeds the sick and the elderly first. It is
 *       redistribution, not a new cost: the same total food, a
 *       different allocation — a meal levied is a meal a sick person
 *       eats instead of a store meal later. The levy only ever takes
 *       surplus (meals above one per living person) and only as many
 *       meals as there are needy people to feed that day, so the
 *       common store never stockpiles food away from the camp.</li>
 *   <li>Festivals: solstice days and the Landfall anniversary are
 *       feast days — song and dance, extra morale, a named festival
 *       ("the Longest Day feast of Year 1").</li>
 *   <li>Inequality/classes: per-person standing — shells held,
 *       specialist status, a council seat — and resentment that can
 *       grow when one person holds much more than the rest.</li>
 *   <li>Diplomacy/treaties: with the far island (BeyondIsland) and
 *       with arriving strangers — a treaty is a named agreement
 *       (trade, no-raiding, shared fishing grounds) with real effects
 *       inside this group (a trade treaty opens a third market slot
 *       and lowers prices; shared fishing grounds put more shells on
 *       the shared beach; no-raiding settles the camp, so resentment
 *       fires half as often). Changing stranger arrival behaviour in
 *       BeyondIsland itself needs a coordinator hook — see
 *       {@link #hasTreaty}.</li>
 *   <li>Nothing here makes the sim easier in any way that matters:
 *       tribute moves food, it does not create it; a festival eats at
 *       most two surplus meals; a specialist's apprentice gains a
 *       little skill a little faster. All chance rolls flow through
 *       {@code sim.civilizationRng}, a dedicated stream seeded from
 *       the world seed, so civilization never re-rolls the world's
 *       luck; all text goes through {@link Phrasing} variant pools
 *       and {@link Sim#log}, so the uniqueness guard applies. State
 *       lives on {@link Sim#civilization} and persists in JSON with
 *       tolerant defaults — a v1.7.6 save loads with no laws, no
 *       shells and no treaties yet.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at 09:00 (hook
 * line marked {@code // v1.8 civilization:}). Every person-attributed
 * line names someone awake (activity != SLEEP); camp-level lines use
 * person id -1.
 */
public final class Civilization {

    // ------------------------------------------------------------ tuning
    /** Skill at which a person becomes the camp's named specialist. */
    static final double SPECIALIST_SKILL = 25;
    /** One-to-one teaching (EndsOfLife) gains 0.4; a school group lesson gains this. */
    static final double SCHOOL_GAIN = 0.8;
    /** An apprentice learning from a specialist gains this per lesson. */
    static final double APPRENTICE_GAIN = 0.5;
    /** Shells found per beachcombing success (plus one with a fishing treaty). */
    static final int SHELLS_PER_FIND = 2;
    /** Chance per awake adult per day to find shells on the beach. */
    static final double SHELL_FIND_CHANCE = 0.10;
    /** Market day: every 7th day (dayNumber % 7 == 3). */
    static final int MARKET_DAY_MOD = 3;
    /** Standing gap (top minus the camp median) at which resentment can grow. */
    static final double RESENTMENT_GAP = 15;
    /** Solstice days of the year (Calendar.dayOfYear): longest and shortest days. */
    static final int SOLSTICE_LONG = 172;
    static final int SOLSTICE_SHORT = 355;

    /** One written law: a short name, the full sentence, what lived event it came from. */
    public static final class Law {
        public String name;
        public String text;
        public String trigger;
        public int writerId;
        public long minute;

        public Law(String name, String text, String trigger, int writerId, long minute) {
            this.name = name;
            this.text = text;
            this.trigger = trigger;
            this.writerId = writerId;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("text", text);
            m.put("trigger", trigger);
            m.put("writer", writerId);
            m.put("minute", minute);
            return m;
        }

        public static Law fromJson(Map<String, Object> m) {
            return new Law(Json.str(m, "name", ""), Json.str(m, "text", ""),
                    Json.str(m, "trigger", "always"), Json.integer(m, "writer", -1),
                    Json.lng(m, "minute", 0));
        }
    }

    /** One festival: its name, the occasion, when it was held. */
    public static final class Festival {
        public String name;
        public String occasion;
        public long minute;

        public Festival(String name, String occasion, long minute) {
            this.name = name;
            this.occasion = occasion;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("occasion", occasion);
            m.put("minute", minute);
            return m;
        }

        public static Festival fromJson(Map<String, Object> m) {
            return new Festival(Json.str(m, "name", ""), Json.str(m, "occasion", ""),
                    Json.lng(m, "minute", 0));
        }
    }

    /** One treaty: its kind, who it is with, when it was signed. */
    public static final class Treaty {
        public String kind;
        public String partner;
        public long minute;

        public Treaty(String kind, String partner, long minute) {
            this.kind = kind;
            this.partner = partner;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("partner", partner);
            m.put("minute", minute);
            return m;
        }

        public static Treaty fromJson(Map<String, Object> m) {
            return new Treaty(Json.str(m, "kind", ""), Json.str(m, "partner", ""),
                    Json.lng(m, "minute", 0));
        }
    }

    /** v2.0 Phase 2b — one lasting apprenticeship: a youth (13–17)
     *  learning a craft from a master, lesson by lesson, until they can
     *  do it alone (craft level reaches KNOWS_AT) or the pairing ends. */
    public static final class Apprenticeship {
        public int masterId;
        public int learnerId;
        public Types.Skill skill;
        public long startedMinute;
        /** Daily lessons given. */
        public int lessons;
        /** Sim minute the pairing ended (-1 = still going). */
        public long endedMinute = -1;
        /** "completed", "master died", "master left", "learner died", "aged out" ("" while going). */
        public String endReason = "";

        public Apprenticeship() {}

        public Apprenticeship(int masterId, int learnerId, Types.Skill skill, long startedMinute) {
            this.masterId = masterId;
            this.learnerId = learnerId;
            this.skill = skill;
            this.startedMinute = startedMinute;
        }

        /** True while the pairing is still going. */
        public boolean active() { return endedMinute < 0; }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("master", masterId);
            m.put("learner", learnerId);
            m.put("skill", skill == null ? "" : skill.name());
            m.put("started", startedMinute);
            m.put("lessons", lessons);
            m.put("ended", endedMinute);
            m.put("endReason", endReason);
            return m;
        }

        public static Apprenticeship fromJson(Map<String, Object> m) {
            Apprenticeship a = new Apprenticeship(Json.integer(m, "master", -1),
                    Json.integer(m, "learner", -1), null, Json.lng(m, "started", 0));
            String skillName = Json.str(m, "skill", "");
            if (!skillName.isEmpty()) {
                try { a.skill = Types.Skill.valueOf(skillName); } catch (IllegalArgumentException ignored) {}
            }
            a.lessons = Json.integer(m, "lessons", 0);
            a.endedMinute = Json.lng(m, "ended", -1);
            a.endReason = Json.str(m, "endReason", "");
            return a;
        }
    }

    // ------------------------------------------------------------ law pool
    // name, text, trigger ("always", "death", "trial", "trade", "child", "shells")
    private static final String[][] LAW_POOL = {
        {"the food law", "No one takes food another gathered.", "always"},
        {"the fire law", "The fire is never left untended.", "always"},
        {"the sick law", "The sick eat first.", "death"},
        {"the sharing law", "What is found is shared.", "trade"},
        {"the tool law", "A tool lent is a tool returned.", "trade"},
        {"the exile law", "No one is cast out without the camp's say.", "trial"},
        {"the burial law", "The dead are buried and named.", "death"},
        {"the children law", "Children are taught, not set to work alone.", "child"},
        {"the shells law", "Shells are counted in the open.", "shells"},
        {"the true-word law", "No one speaks false of another before the camp.", "trial"},
    };

    /** Charge -> law name. The coordinator's one-line Customs hook reads this. */
    public Law lawForCharge(String charge) {
        if (charge == null) return firstLaw();
        String want;
        switch (charge) {
            case "theft":
            case "hoarding":
                want = "the food law";
                break;
            case "lying":
                want = "the true-word law";
                break;
            case "ownership":
                want = "the tool law";
                break;
            case "murder":
                want = "the exile law";
                break;
            default:
                want = "the food law";
                break;
        }
        for (Law l : laws) if (want.equals(l.name)) return l;
        return firstLaw();
    }

    private Law firstLaw() {
        return laws.isEmpty() ? null : laws.get(0);
    }

    /** Specialist title per skill. */
    public static String titleFor(Types.Skill s) {
        switch (s) {
            case FISHING: return "the fisher";
            case FORAGING: return "the forager";
            case FIRE_MAKING: return "the fire-keeper";
            case SHELTER_BUILDING: return "the builder";
            case COOKING: return "the cook";
            case WATER_FINDING: return "the water-finder";
            case TOOL_MAKING: return "the tool-maker";
            case HUNTING: return "the hunter";
            case HEALING: return "the healer";
            case PLANT_KNOWLEDGE: return "the herb-keeper";
            case SWIMMING: return "the swimmer";
            case CLIMBING: return "the climber";
            case KNOT_TYING: return "the knot-tier";
            case PRESERVING: return "the preserver";
            case LEADERSHIP: return "the speaker";
            case TEACHING: return "the teacher";
            default: return "the specialist";
        }
    }

    // ------------------------------------------------------------ state
    /** The written laws, oldest first. */
    public final List<Law> laws = new ArrayList<>();
    /** Shells held per person id (insertion order = deterministic). */
    public final Map<Integer, Integer> shellsHeld = new LinkedHashMap<>();
    /** Named specialists: person id -> title ("the fisher"). */
    public final Map<Integer, String> specialists = new LinkedHashMap<>();
    /** Festivals held, oldest first. */
    public final List<Festival> festivals = new ArrayList<>();
    /** Treaties signed, oldest first. */
    public final List<Treaty> treaties = new ArrayList<>();
    /** Trial citation keys already logged ("accusedId:openedMinute"). */
    public final List<String> citedTrialKeys = new ArrayList<>();
    /** Meals currently held in the common (tribute) store. */
    public double tributeStore;
    /** Last school teacher, and when the last school session ran. */
    public int lastSchoolTeacherId = -1;
    public long lastSchoolMinute = -1;
    /** v2.0 Phase 2b: where the school meets (place ordinal, -1 = the
     *  school has never met yet). Set once, on the first session, to
     *  the teacher's place — the school's place, from then on. */
    public int schoolPlaceOrdinal = -1;
    /** v2.0 Phase 2b: lasting apprenticeships, oldest first (ended ones
     *  kept, for the record). */
    public final List<Apprenticeship> apprenticeships = new ArrayList<>();
    /** Last festival name, for the front page. */
    public String lastFestivalName = "";
    /** Last resentful person, for the person page. */
    public int lastResentfulId = -1;
    /** Last resentment minute; -100000 so the first event is never
     *  blocked by the fortnight cooldown (the draft's -1 blocked it
     *  forever in staged runs, where elapsed time never advances). */
    public long lastResentmentMinute = -100000;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int lawsWritten;
    public int marketTrades;
    public int festivalsHeld;
    public int specialistsNamed;
    public int treatiesSigned;
    public int marketDays;
    public int shellsMinted;
    public int schoolSessions;
    public int schoolChildrenTaught;
    public int apprenticeLessons;
    /** v2.0 Phase 2b: lasting apprenticeships formed / completed. */
    public int apprenticeshipsFormed;
    public int apprenticeshipsCompleted;
    public int tributeCollected;
    public int tributeSpent;
    public int resentmentEvents;
    public int trialCitations;

    // ------------------------------------------------------------ accessors

    /** Shells one person holds (0 when they hold none). */
    public int shellsOf(int personId) {
        return shellsHeld.getOrDefault(personId, 0);
    }

    /** All shells in the camp. */
    public int totalShells() {
        int n = 0;
        for (int v : shellsHeld.values()) n += v;
        return n;
    }

    /** True when a treaty of this kind ("trade", "no-raiding", "shared fishing") is signed. */
    public boolean hasTreaty(String kind) {
        for (Treaty t : treaties) if (kind.equals(t.kind)) return true;
        return false;
    }

    /** A person's standing: shells held, specialist status, a council seat. */
    public double standingOf(Sim sim, Person p) {
        if (p == null) return 0;
        double s = shellsOf(p.id);
        if (specialists.containsKey(p.id)) s += 12;
        Person leader = sim.customs.leader(sim);
        if (leader != null && leader.id == p.id) s += 15;
        return s;
    }

    /** The camp's median standing (living adults), for the resentment gap. */
    public double medianStanding(Sim sim) {
        List<Double> vals = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.young(p)) vals.add(standingOf(sim, p));
        }
        vals.sort(Double::compareTo);
        if (vals.isEmpty()) return 0;
        return vals.get(vals.size() / 2);
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at 09:00 (daytime content). */
    public void tickDaily(Sim sim) {
        maybeWriteLaws(sim);
        maybeAddLaw(sim);
        maybeGatherShells(sim);
        maybeMarketDay(sim);
        maybeNameSpecialists(sim);
        // v2.0 Phase 2b: lasting apprentices get their daily lesson
        // before new pairings are formed (a pairing formed today starts
        // its lessons tomorrow).
        apprenticeTick(sim);
        maybeApprentice(sim);
        maybeSchool(sim);
        maybeTribute(sim);
        maybeFestival(sim);
        maybeResentment(sim);
        maybeTreaty(sim);
        citeTrials(sim);
    }

    // ------------------------------------------------------------ laws

    private boolean triggerTrue(Sim sim, String trigger) {
        switch (trigger) {
            case "always": return true;
            case "death":
                for (Person p : sim.people) if (!p.alive && !p.departed) return true;
                return false;
            case "trial": return sim.customs.trials > 0;
            case "trade": return sim.customs.trades > 0 || marketTrades > 0;
            case "child":
                for (Person p : sim.people) if (p.alive && p.ageYears == 0) return true;
                return false;
            case "shells": return totalShells() >= 10 || marketTrades > 0;
            default: return false;
        }
    }

    private boolean hasLaw(String name) {
        for (Law l : laws) if (name.equals(l.name)) return true;
        return false;
    }

    private Person lawWriter(Sim sim) {
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.activity == Types.Activity.SLEEP) continue;
            double s = p.skill(Types.Skill.LEADERSHIP);
            if (best == null || s > bestSkill) { best = p; bestSkill = s; }
        }
        return best;
    }

    /** Staged entry (also used by the probe): write the first laws now. */
    public void writeLaws(Sim sim) {
        Person writer = lawWriter(sim);
        if (writer == null) return;
        List<String[]> wanted = new ArrayList<>();
        for (String[] row : LAW_POOL) {
            if (triggerTrue(sim, row[2]) && !hasLaw(row[0])) wanted.add(row);
        }
        // Always-laws first so the record is never empty, then lived-event laws.
        wanted.sort((a, b) -> {
            int ao = "always".equals(a[2]) ? 0 : 1;
            int bo = "always".equals(b[2]) ? 0 : 1;
            return Integer.compare(ao, bo);
        });
        int take = Math.min(7, Math.max(3, wanted.size()));
        if (take <= 0) return;
        int added = 0;
        for (int i = 0; i < take && i < wanted.size(); i++) {
            String[] row = wanted.get(i);
            laws.add(new Law(row[0], row[1], row[2], writer.id, sim.elapsedMinutes));
            added++;
        }
        lawsWritten = laws.size();
        Law first = laws.get(0);
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, writer.id, Phrasing.pick(sim, sim.civilizationRng,
                writer.firstName + " wrote down the camp's first laws — " + added + " of them, starting with " + first.name + ": " + first.text,
                writer.firstName + " scratched the laws into a flat stone by the fire: " + added + " laws, and the first is " + first.name + " — " + first.text,
                "The camp has laws now. " + writer.firstName + " wrote " + added + " of them down, and read them out loud so everyone would know them.",
                writer.firstName + " wrote the laws out where everyone could see them — " + added + " laws, plain as daylight, the first of them " + first.name + ".",
                "They are written down now, not just said: " + writer.firstName + " set down " + added + " laws for the camp, beginning with " + first.text,
                writer.firstName + " took a piece of bark and wrote the camp's laws on it, " + added + " in all, and propped it by the fire."));
    }

    private void maybeWriteLaws(Sim sim) {
        if (!laws.isEmpty()) return;
        if (sim.aliveCount() < 8) return;
        if (sim.customs.councils <= 0) return;
        if (!sim.civilizationRng.chance(0.5)) return;
        writeLaws(sim);
    }

    /** A later lived event can add one more law, up to the full seven. */
    private void maybeAddLaw(Sim sim) {
        if (laws.isEmpty() || laws.size() >= 7) return;
        if (!sim.civilizationRng.chance(0.20)) return;
        Person writer = lawWriter(sim);
        if (writer == null) return;
        for (String[] row : LAW_POOL) {
            if (hasLaw(row[0])) continue;
            if (!triggerTrue(sim, row[2])) continue;
            laws.add(new Law(row[0], row[1], row[2], writer.id, sim.elapsedMinutes));
            lawsWritten = laws.size();
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, writer.id, Phrasing.pick(sim, sim.civilizationRng,
                    writer.firstName + " added a law to the stone: " + row[0] + " — " + row[1],
                    "There is a new law now. " + writer.firstName + " added " + row[0] + ": " + row[1],
                    writer.firstName + " wrote one more law beside the others — " + row[0] + ". " + row[1],
                    "The laws grew by one today: " + writer.firstName + " added " + row[0] + "."));
            return;
        }
    }

    /** Cite a law by name for each trial resolved today that has not been cited yet. */
    public void citeTrials(Sim sim) {
        if (laws.isEmpty()) return;
        long dayStart = (long) sim.dayNumber() * Sim.DAY_MINUTES;
        for (Customs.Trial t : sim.customs.trialRecord()) {
            if (t.resolvedMinute < dayStart) continue;
            citeTrial(sim, t);
        }
    }

    /** Cite the law for one resolved trial, once. Called from
     *  {@link #citeTrials} and — the v1.9 lawForCharge hook — from
     *  {@link Customs} the moment a trial resolves, so the citation
     *  lands with the verdict instead of a day later. The hook only
     *  cites laws that already exist: it changes no verdict, no
     *  outcome, no affinity — a trial on a tree with no laws written
     *  behaves exactly as before (lawForCharge returns null, and the
     *  citedTrialKeys guard keeps a trial from ever being cited
     *  twice). */
    public void citeTrial(Sim sim, Customs.Trial t) {
        if (laws.isEmpty() || t == null) return;
        if ("pending".equals(t.verdict)) return;
        if (t.resolvedMinute < 0) return;
        String key = t.accusedId + ":" + t.openedMinute;
        if (citedTrialKeys.contains(key)) return;
        Law law = lawForCharge(t.charge);
        if (law == null) return;
        citedTrialKeys.add(key);
        trialCitations++;
        Person accused = sim.getPerson(t.accusedId);
        String accusedName = accused == null ? "someone" : accused.firstName;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1, Phrasing.pick(sim, sim.civilizationRng,
                "When the trial of " + accusedName + " was settled, the council read out " + law.name + ": " + law.text,
                "The trial of " + accusedName + " was judged under " + law.name + " — " + law.text,
                accusedName + "'s trial was settled by " + law.name + ". The law says: " + law.text,
                "The council settled " + accusedName + "'s trial, and " + law.name + " was the law they stood on: " + law.text,
                "For " + accusedName + "'s trial the camp turned to " + law.name + ", and the law was read aloud: " + law.text));
    }

    // ------------------------------------------------------------ shells + market

    private void maybeGatherShells(Sim sim) {
        int bonus = hasTreaty("shared fishing") ? 1 : 0;
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p) || p.activity == Types.Activity.SLEEP) continue;
            if (totalShells() >= 300) return;
            if (!sim.civilizationRng.chance(SHELL_FIND_CHANCE)) continue;
            int found = SHELLS_PER_FIND + bonus;
            shellsHeld.put(p.id, shellsOf(p.id) + found);
            shellsMinted += found;
        }
    }

    /** Price of a meal in shells: scarcity moves it. */
    public int mealPrice(Sim sim) {
        int alive = Math.max(1, sim.aliveCount());
        double meals = sim.island.totalMeals(sim.elapsedMinutes);
        int price = meals < alive ? 4 : meals < 2 * alive ? 2 : 1;
        if (hasTreaty("trade")) price = Math.max(1, price - 1);
        return price;
    }

    /** Price of a tool in shells: a scarce kind costs more. */
    public int toolPrice(Sim sim, Types.ToolType type) {
        int count = 0;
        for (Tool t : sim.island.tools) if (t.type == type && t.condition > 10) count++;
        int price = 3 + Math.max(0, 3 - count);
        if (price > 6) price = 6;
        if (hasTreaty("trade")) price = Math.max(1, price - 1);
        return price;
    }

    private String toolName(Tool t) {
        return t.type.name().toLowerCase().replace('_', ' ');
    }

    /** Market slots per market day: two, three with a trade treaty. */
    public int marketSlots() {
        return hasTreaty("trade") ? 3 : 2;
    }

    /** Staged entry (also used by the probe): run one market day now, forcing trades. */
    public void runMarket(Sim sim) {
        marketDays++;
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.young(p) && p.activity != Types.Activity.SLEEP && !p.exiled) adults.add(p);
        }
        adults.sort((a, b) -> Integer.compare(a.id, b.id));
        int slots = marketSlots();
        for (int slot = 0; slot < slots; slot++) {
            if (!oneTrade(sim, adults)) break;
        }
    }

    private void maybeMarketDay(Sim sim) {
        if (sim.dayNumber() % 7 != MARKET_DAY_MOD) return;
        if (!sim.civilizationRng.chance(0.75)) return;
        runMarket(sim);
    }

    /** One real exchange: a meal from a personal store, or a tool, for shells.
     *  A bought meal is EATEN, not stashed: the buyer must be hungry
     *  (hunger below the 55 the Agent eats at) and eats it on the spot,
     *  exactly as a store meal feeds (+40 hunger, +12 blood sugar).
     *  The draft stashed the meal in the buyer's personal store — a
     *  reserve eaten only when the camp stores are empty — while the
     *  seller re-stashed from the camp stores, so every meal trade
     *  parked a camp meal where it might never be eaten (and lost it
     *  outright when the buyer died). Meal trades alone wiped three
     *  healthy seeds (99, 1234, 31337: 0 founders each, against 5/7/6
     *  with the flag off). The seller keeps a reserve of their own. */
    private boolean oneTrade(Sim sim, List<Person> adults) {
        // A meal for shells: the seller has a meal to spare, the buyer has shells and is hungry.
        int price = mealPrice(sim);
        for (Person seller : adults) {
            if (sim.planning.personalMeals(seller) < 2) continue;
            for (Person buyer : adults) {
                if (buyer.id == seller.id || shellsOf(buyer.id) < price) continue;
                if (buyer.body.hunger >= 55) continue;
                sim.planning.takePersonalMeals(seller.id, 1);
                buyer.body.hunger = Body.clamp(buyer.body.hunger + 40, 0, 100);
                buyer.body.bloodSugar = Body.clamp(buyer.body.bloodSugar + 12, 40, 300);
                buyer.lastAteMinute = sim.elapsedMinutes;
                shellsHeld.put(buyer.id, shellsOf(buyer.id) - price);
                shellsHeld.put(seller.id, shellsOf(seller.id) + price);
                marketTrades++;
                recordTrade(sim, seller, buyer);
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, seller.id, Phrasing.pick(sim, sim.civilizationRng,
                        seller.firstName + " sold " + buyer.firstName + " a meal from " + Phrasing.poss(seller) + " own store for " + price + (price == 1 ? " shell" : " shells") + ".",
                        buyer.firstName + " paid " + seller.firstName + " " + price + (price == 1 ? " shell" : " shells") + " for a meal, and ate better for it.",
                        "On market day " + seller.firstName + " traded a meal to " + buyer.firstName + " for " + price + (price == 1 ? " shell" : " shells") + ".",
                        seller.firstName + " handed " + buyer.firstName + " a meal and took " + price + (price == 1 ? " shell" : " shells") + " for it, counted out in the open.",
                        buyer.firstName + " bought a meal off " + seller.firstName + " for " + price + (price == 1 ? " shell" : " shells") + ", and nobody thought it strange any more.",
                        "A meal changed hands on market day: " + price + (price == 1 ? " shell" : " shells") + " from " + buyer.firstName + " to " + seller.firstName + ".",
                        seller.firstName + " sold a meal to " + buyer.firstName + " for " + price + (price == 1 ? " shell" : " shells") + ", and both of them walked off satisfied.",
                        buyer.firstName + " counted out " + price + (price == 1 ? " shell" : " shells") + " to " + seller.firstName + " for a meal from the store."));
                return true;
            }
        }
        // A tool for shells: the seller owns a SPARE usable tool the buyer does not have.
        // Selling one's only tool strands the seller's own work — the tool
        // migrates to someone who may never use it while its maker goes
        // without (seed 31337 stayed at 2 founders on tool trades alone).
        for (Person seller : adults) {
            for (Tool tool : new ArrayList<>(sim.island.tools)) {
                if (tool.ownerId != seller.id || tool.condition <= 10 || tool.lentToId >= 0) continue;
                if (countUsableTools(sim, seller, tool.type) < 2) continue;
                int tPrice = toolPrice(sim, tool.type);
                for (Person buyer : adults) {
                    if (buyer.id == seller.id || shellsOf(buyer.id) < tPrice) continue;
                    if (hasUsableTool(sim, buyer, tool.type)) continue;
                    tool.ownerId = buyer.id;
                    shellsHeld.put(buyer.id, shellsOf(buyer.id) - tPrice);
                    shellsHeld.put(seller.id, shellsOf(seller.id) + tPrice);
                    marketTrades++;
                    recordTrade(sim, seller, buyer);
                    String good = toolName(tool);
                    sim.log(sim.elapsedMinutes, EventLog.SOCIAL, seller.id, Phrasing.pick(sim, sim.civilizationRng,
                            seller.firstName + " sold " + buyer.firstName + " the " + good + " for " + tPrice + " shells.",
                            buyer.firstName + " paid " + seller.firstName + " " + tPrice + " shells for the " + good + ", and carried it off.",
                            "On market day the " + good + " changed hands: " + tPrice + " shells from " + buyer.firstName + " to " + seller.firstName + ".",
                            seller.firstName + " traded the " + good + " to " + buyer.firstName + " for " + tPrice + " shells, counted out in the open.",
                            buyer.firstName + " bought the " + good + " off " + seller.firstName + " for " + tPrice + " shells.",
                            "A " + good + " sold on market day for " + tPrice + " shells — " + buyer.firstName + " has it now."));
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasUsableTool(Sim sim, Person p, Types.ToolType type) {
        for (Tool t : sim.island.tools) {
            if (t.type == type && t.condition > 10 && (t.ownerId == p.id || t.lentToId == p.id)) return true;
        }
        return false;
    }

    private static int countUsableTools(Sim sim, Person p, Types.ToolType type) {
        int n = 0;
        for (Tool t : sim.island.tools) {
            if (t.type == type && t.condition > 10 && t.ownerId == p.id && t.lentToId < 0) n++;
        }
        return n;
    }

    /** Record the exchange in the relationship store, the way Customs records a trade. */
    private void recordTrade(Sim sim, Person seller, Person buyer) {
        sim.relationships.noteKindness(sim, seller, buyer, 3);
        Relationship rel = sim.relationships.relationship(sim, buyer, seller);
        rel.gratitude = Relationship.clamp(rel.gratitude + 4);
        seller.changeAffinity(buyer.id, 2);
        buyer.changeAffinity(seller.id, 3);
        buyer.changeTrust(seller.id, 2);
    }

    // ------------------------------------------------------------ specialists + apprentices

    private void maybeNameSpecialists(Sim sim) {
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p)) continue;
            for (Types.Skill s : Types.Skill.values()) {
                if (p.skill(s) < SPECIALIST_SKILL) continue;
                if (specialists.containsKey(p.id)) continue;
                // One specialist per skill: the first to pass 25 keeps the title.
                boolean taken = false;
                for (Map.Entry<Integer, String> e : specialists.entrySet()) {
                    if (titleFor(s).equals(e.getValue())) { taken = true; break; }
                }
                if (taken) continue;
                if (p.activity == Types.Activity.SLEEP) continue;
                specialists.put(p.id, titleFor(s));
                specialistsNamed = specialists.size();
                String skillName = s.name().toLowerCase().replace('_', ' ');
                sim.log(sim.elapsedMinutes, EventLog.MILESTONE, p.id, Phrasing.pick(sim, sim.civilizationRng,
                        p.firstName + " is " + titleFor(s) + " now — nobody on the island knows " + skillName + " the way " + Phrasing.subj(p) + " does.",
                        "The camp calls " + p.firstName + " " + titleFor(s) + " now. It is not a title anyone gave " + Phrasing.obj(p) + " — it is just what " + Phrasing.subj(p) + " is.",
                        p.firstName + " has become " + titleFor(s) + ", and everyone says so when they need " + skillName + " done right.",
                        "When the camp needs " + skillName + ", they go to " + p.firstName + " now. " + Phrasing.subjCap(p) + " is " + titleFor(s) + ".",
                        p.firstName + " is the camp's " + titleFor(s) + " — the skill is past question, and the name stuck.",
                        "Nobody argues about it any more: " + p.firstName + " is " + titleFor(s) + "."));
                return; // one naming a day, so the titles land one at a time
            }
        }
    }

    private void maybeApprentice(Sim sim) {
        if (specialists.isEmpty()) return;
        if (!sim.civilizationRng.chance(0.30)) return;
        List<Integer> ids = new ArrayList<>(specialists.keySet());
        ids.sort(Integer::compareTo);
        Person master = sim.getPerson(ids.get(sim.civilizationRng.nextInt(ids.size())));
        if (master == null || !master.alive || master.activity == Types.Activity.SLEEP) return;
        if (!Realism.inCamp(sim, master)) return; // v2.0: nobody teaches from the far side of the island
        Types.Skill skill = null;
        for (Types.Skill s : Types.Skill.values()) {
            if (titleFor(s).equals(specialists.get(master.id))) { skill = s; break; }
        }
        if (skill == null) return;
        // v2.0 Phase 2b: a youth (13–17) — too old for school, not yet
        // an adult — may be taken on as a lasting apprentice instead of
        // a one-off lesson, when the master truly knows the craft.
        if (master.skill(skill) >= Knowledge.KNOWS_AT) {
            List<Person> youths = new ArrayList<>();
            for (Person p : sim.people) {
                if (p.alive && p.ageYears >= 13 && p.ageYears < 18 && p.id != master.id
                        && p.activity != Types.Activity.SLEEP
                        && p.skill(skill) < master.skill(skill) - 10
                        && activeApprenticeshipFor(p.id) == null) youths.add(p);
            }
            if (!youths.isEmpty()) {
                youths.sort((a, b) -> Integer.compare(a.id, b.id));
                Person youth = youths.get(sim.civilizationRng.nextInt(youths.size()));
                formApprenticeship(sim, master, youth, skill);
                return;
            }
        }
        List<Person> learners = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 18 && p.id != master.id && Realism.inCamp(sim, p)
                    && p.activity != Types.Activity.SLEEP
                    && p.skill(skill) < master.skill(skill) - 10) learners.add(p);
        }
        if (learners.isEmpty()) return;
        learners.sort((a, b) -> Integer.compare(a.id, b.id));
        Person learner = learners.get(sim.civilizationRng.nextInt(learners.size()));
        learner.practice(skill, APPRENTICE_GAIN, sim.elapsedMinutes);
        apprenticeLessons++;
        if (!sim.civilizationRng.chance(0.5)) return;
        String skillName = skill.name().toLowerCase().replace('_', ' ');
        sim.log(sim.elapsedMinutes, EventLog.SKILL, learner.id, Phrasing.pick(sim, sim.civilizationRng,
                master.firstName + " showed " + learner.firstName + " a trick of " + skillName + " that only " + titleFor(skill) + " would know.",
                learner.firstName + " learned " + skillName + " at " + master.firstName + "'s elbow today, and it went faster than learning alone.",
                master.firstName + " took " + learner.firstName + " on as an apprentice in " + skillName + " for the day.",
                learner.firstName + " spent the day working beside " + master.firstName + ", and " + skillName + " came quicker that way.",
                "An apprentice lesson: " + master.firstName + " showing " + learner.firstName + " how " + skillName + " is really done.",
                learner.firstName + " watched " + master.firstName + " work, and tried it " + Phrasing.refl(learner) + ", and got further than " + Phrasing.subj(learner) + " would have alone."));
    }

    // ------------------------------------------------------------ apprenticeships (v2.0 Phase 2b)

    /** The learner's active apprenticeship, or null. */
    public Apprenticeship activeApprenticeshipFor(int learnerId) {
        for (Apprenticeship ap : apprenticeships) {
            if (ap.active() && ap.learnerId == learnerId) return ap;
        }
        return null;
    }

    /** Active apprenticeships standing right now. */
    public int activeApprenticeships() {
        int n = 0;
        for (Apprenticeship ap : apprenticeships) if (ap.active()) n++;
        return n;
    }

    /** Form a lasting apprenticeship (staged entry for the probe). */
    public Apprenticeship formApprenticeship(Sim sim, Person master, Person learner, Types.Skill skill) {
        if (master == null || learner == null || skill == null) return null;
        if (!master.alive || !learner.alive) return null;
        if (activeApprenticeshipFor(learner.id) != null) return null;
        Apprenticeship ap = new Apprenticeship(master.id, learner.id, skill, sim.elapsedMinutes);
        apprenticeships.add(ap);
        apprenticeshipsFormed++;
        String skillName = skill.name().toLowerCase().replace('_', ' ');
        sim.log(sim.elapsedMinutes, EventLog.SKILL, learner.id, dayTag(sim, Phrasing.pick(sim, sim.civilizationRng,
                master.firstName + " has taken " + learner.firstName + " on as an apprentice in " + skillName + " — not a lesson for a day, but a craft to learn properly, lesson by lesson.",
                learner.firstName + " is " + master.firstName + "'s apprentice now, learning " + skillName + " at " + Phrasing.obj(master) + " elbow until " + Phrasing.subj(learner) + " can do it alone.",
                "An apprenticeship: " + learner.firstName + " learning " + skillName + " from " + master.firstName + ", day after day, until the craft is theirs.")));
        return ap;
    }

    /** Daily lessons for lasting apprenticeships. A lesson is a practice
     *  gain plus a taught lesson through Knowledge's own wire, so the
     *  craft itself moves toward the master's level — the point of the
     *  pairing. Lessons are silent; formation and a master's death are
     *  the logged moments, and completion is announced by Knowledge's
     *  own crossing line, not a second one here. */
    void apprenticeTick(Sim sim) {
        for (Apprenticeship ap : apprenticeships) {
            if (!ap.active()) continue;
            Person master = sim.getPerson(ap.masterId);
            Person learner = sim.getPerson(ap.learnerId);
            if (master == null || !master.alive) { endApprenticeship(sim, ap, "master died"); continue; }
            if (learner == null || !learner.alive) { endApprenticeship(sim, ap, "learner died"); continue; }
            if (Escape.isAway(sim, master.id)) { endApprenticeship(sim, ap, "master left"); continue; }
            if (Escape.isAway(sim, learner.id)) { endApprenticeship(sim, ap, "learner left"); continue; }
            if (learner.ageYears >= 18) { endApprenticeship(sim, ap, "aged out"); continue; }
            Knowledge.Craft c = Knowledge.Craft.forSkill(ap.skill);
            if (c != null && sim.knowledge.level(learner.id, c) >= Knowledge.KNOWS_AT) {
                endApprenticeship(sim, ap, "completed");
                continue;
            }
            // v1.7.3 sleep coherence: a lesson is a waking act.
            if (master.activity == Types.Activity.SLEEP || learner.activity == Types.Activity.SLEEP) continue;
            learner.practice(ap.skill, APPRENTICE_GAIN, sim.elapsedMinutes);
            Knowledge.noteTaught(sim, master, learner, ap.skill);
            ap.lessons++;
            apprenticeLessons++;
            if (c != null && sim.knowledge.level(learner.id, c) >= Knowledge.KNOWS_AT) {
                endApprenticeship(sim, ap, "completed");
            }
        }
    }

    /** End a pairing. Only a master's death or departure is logged;
     *  completion is announced by Knowledge's crossing line, a learner's
     *  death is logged with the death itself, and coming of age needs no
     *  announcement — the learner is an adult now, and the one-off
     *  lessons take over. */
    private void endApprenticeship(Sim sim, Apprenticeship ap, String reason) {
        if (!ap.active()) return;
        ap.endedMinute = sim.elapsedMinutes;
        ap.endReason = reason;
        if ("completed".equals(reason)) apprenticeshipsCompleted++;
        if ("master died".equals(reason) || "master left".equals(reason)) {
            Person learner = sim.getPerson(ap.learnerId);
            Person master = sim.getPerson(ap.masterId);
            if (learner == null || !learner.alive || master == null) return;
            String skillName = ap.skill == null ? "the craft" : ap.skill.name().toLowerCase().replace('_', ' ');
            String why = "master died".equals(reason)
                    ? master.firstName + "'s death" : master.firstName + " sailing away";
            sim.log(sim.elapsedMinutes, EventLog.SKILL, learner.id, dayTag(sim, Phrasing.pick(sim, sim.civilizationRng,
                    learner.firstName + "'s apprenticeship in " + skillName + " ended with " + why + " — the lessons stop, and what was learned stays.",
                    "The apprenticeship is over: " + learner.firstName + " was learning " + skillName + " from " + master.firstName + ", and " + why + " ended it.",
                    learner.firstName + " keeps what " + master.firstName + " taught " + Phrasing.obj(learner) + " of " + skillName + " — the apprenticeship ended with " + why + ".")));
        }
    }

    // ------------------------------------------------------------ school

    /** Children of school age (3-12), alive, sorted by id. */
    public List<Person> schoolChildren(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 3 && p.ageYears < 13) out.add(p);
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    /** The school's place, or null before the first session. */
    public Types.Place schoolPlace() {
        if (schoolPlaceOrdinal < 0 || schoolPlaceOrdinal >= Types.Place.values().length) return null;
        return Types.Place.values()[schoolPlaceOrdinal];
    }

    /** The school's place as a short display name, or null before the first session. */
    public String schoolPlaceName() {
        Types.Place sp = schoolPlace();
        return sp == null ? null : placeName(sp);
    }

    /** The most skilled awake adult, and their best skill — or null when no one qualifies. */
    public Person schoolTeacher(Sim sim) {
        Person best = null;
        double bestSkill = 5;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 18 || p.activity == Types.Activity.SLEEP) continue;
            for (Types.Skill s : Types.Skill.values()) {
                if (p.skill(s) > bestSkill) { bestSkill = p.skill(s); best = p; }
            }
        }
        return best;
    }

    /** Staged entry (also used by the probe): run one school session now. */
    public void teachSchool(Sim sim) {
        List<Person> children = schoolChildren(sim);
        if (children.isEmpty()) return;
        Person teacher = schoolTeacher(sim);
        if (teacher == null) return;
        // v2.0 Phase 2b: the school has a place — set once, on the first
        // session, to the teacher's place.
        if (schoolPlaceOrdinal < 0) schoolPlaceOrdinal = teacher.location.ordinal();
        // v2.0 Phase 2b: prefer a craft whose sole living knower is the
        // teacher, so the craft is taught before it can die with them.
        Types.Skill best = atRiskSkill(sim, teacher);
        if (best == null) {
            double bestVal = -1;
            for (Types.Skill s : Types.Skill.values()) {
                if (teacher.skill(s) > bestVal) { bestVal = teacher.skill(s); best = s; }
            }
        }
        if (best == null) return;
        for (Person child : children) {
            child.practice(best, SCHOOL_GAIN, sim.elapsedMinutes);
            schoolChildrenTaught++;
        }
        schoolSessions++;
        lastSchoolTeacherId = teacher.id;
        lastSchoolMinute = sim.elapsedMinutes;
        String skillName = best.name().toLowerCase().replace('_', ' ');
        String childNames = childNames(children);
        sim.log(sim.elapsedMinutes, EventLog.SKILL, teacher.id, Phrasing.pick(sim, sim.civilizationRng,
                teacher.firstName + " taught school today — " + childNames + ", all together, learning " + skillName + ".",
                "School met by the fire: " + teacher.firstName + " teaching " + childNames + " " + skillName + ", all at once.",
                teacher.firstName + " gathered the children and taught them " + skillName + " in a group, and it went faster than one by one.",
                "The children learned " + skillName + " together today, " + teacher.firstName + " teaching them all at once.",
                teacher.firstName + " held school for " + childNames + " — " + skillName + ", taught to the whole group together.",
                "School today: " + teacher.firstName + " with " + childNames + ", " + skillName + " for everyone at once."));
    }

    private String childNames(List<Person> children) {
        if (children.size() == 1) return children.get(0).firstName;
        if (children.size() == 2) return children.get(0).firstName + " and " + children.get(1).firstName;
        return children.get(0).firstName + ", " + children.get(1).firstName
                + " and " + (children.size() - 2) + " more";
    }

    /** Short place name for a display line (same wording as DarkDeeds). */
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

    /** Tag a log line with its day number, so the sentence is unique
     *  by construction and {@code Phrasing.varyIfUsed} never needs an
     *  aliveRng draw to de-duplicate it (see PairFormation.dayTag). */
    private static String dayTag(Sim sim, String text) {
        return text + " (Day " + (sim.dayNumber() + 1) + ")";
    }

    /** v2.0 Phase 2b: the teacher's skill to teach, preferring a craft
     *  whose sole living knower is the teacher — the craft that dies
     *  with them unless the children learn it. The practice in school
     *  pulls the children's craft level up through Knowledge's
     *  learn-by-doing wire, so the preference is a real transfer, not a
     *  display choice. Returns null when the teacher knows no craft at
     *  KNOWS_AT or better. */
    private Types.Skill atRiskSkill(Sim sim, Person teacher) {
        Types.Skill pick = null;
        double pickVal = -1;
        for (Types.Skill s : Types.Skill.values()) {
            if (teacher.skill(s) < Knowledge.KNOWS_AT) continue;
            Knowledge.Craft c = Knowledge.Craft.forSkill(s);
            if (c == null) continue;
            Person sole = sim.knowledge.soleKnower(sim, c);
            if (sole == null || sole.id != teacher.id) continue;
            if (teacher.skill(s) > pickVal) { pickVal = teacher.skill(s); pick = s; }
        }
        return pick;
    }

    private void maybeSchool(Sim sim) {
        if (schoolChildren(sim).isEmpty()) return;
        // v2.0 Phase 2b: the school meets every day there are children —
        // a daily shape, not a coin toss.
        teachSchool(sim);
    }

    // ------------------------------------------------------------ tribute

    /** Who the common store feeds first: the sick, the elderly, the withdrawing — and hungry.
     *  Hungry means below 50: a tribute meal then substitutes exactly for
     *  a store meal the person would have eaten anyway, with nothing lost
     *  to the 100 cap even when the levied meal is meat (50 + 50 = 100).
     *  Feeding the merely peckish wasted the overflow and, across the
     *  levied meals of a year, helped starve a marginal seed. */
    public List<Person> tributeNeedy(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            if (p.body.hunger >= 50) continue;
            boolean sick = p.body.overallHealth() < 75
                    || p.body.hasCondition(Types.ConditionType.INFECTION)
                    || p.body.hasCondition(Types.ConditionType.FEVER)
                    || p.body.hasCondition(Types.ConditionType.ILLNESS)
                    || p.body.hasCondition(Types.ConditionType.STARVATION);
            boolean old = p.ageYears >= 60;
            boolean withdrawing = p.mind.isWithdrawing();
            if (sick || old || withdrawing) out.add(p);
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    /** Remove up to n unspoiled meals from the camp stores. Returns how many were taken.
     *  Meals are fractional, so the accounting is double throughout — an
     *  int-truncated counter never advances on sub-meal items and would
     *  drain the whole store (the v1.8.0 draft's wipe bug: the levy took
     *  far more than it counted). */
    public double removeMeals(Sim sim, double n) {
        double taken = 0;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (taken >= n - 1e-9) break;
            if (f.isSpoiled(sim.elapsedMinutes) || f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            double take = Math.min(f.meals, n - taken);
            f.meals -= take;
            taken += take;
            if (f.meals <= 0.001) sim.island.foodStores.remove(f);
        }
        return taken;
    }

    /** Base hunger a store meal of this kind restores — the same values
     *  Agent.resolveEat uses (meat / cooked fish 50, fruit 30, else 40). */
    static double mealNutrition(Types.FoodKind kind) {
        if (kind == Types.FoodKind.MEAT || kind == Types.FoodKind.FISH_COOKED) return 50;
        if (kind == Types.FoodKind.FRUIT) return 30;
        return 40;
    }

    /** Nutrition held in the common store, alongside {@link #tributeStore}:
     *  the summed base nutrition of the levied meals. Feeding pays the
     *  average per held meal, so the levy moves food without destroying
     *  any of it — a levied meat meal feeds 50, a levied fruit meal 30.
     *  (The draft fed a flat +40: every levied meat meal lost 10, and
     *  seed 7 still wiped on tribute alone with the flat rate.) */
    public double tributeNutrition;

    /** Nutrition of the first n meals removeMeals would take, in the
     *  same order and with the same skips — called just before the
     *  removal so the two traversals agree. */
    private double levyNutrition(Sim sim, double n) {
        double taken = 0, nutrition = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (taken >= n - 1e-9) break;
            if (f.isSpoiled(sim.elapsedMinutes) || f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            double take = Math.min(f.meals, n - taken);
            nutrition += take * mealNutrition(f.kind);
            taken += take;
        }
        return nutrition;
    }

    /** Staged entry (also used by the probe): levy tribute and spend it on the needy now. */
    public void collectAndSpendTribute(Sim sim) {
        // Spend what the common store already holds first.
        int spentToday = spendTribute(sim);
        if (sim.customs.councils > 0) {
            List<Person> needy = tributeNeedy(sim);
            if (!needy.isEmpty()) {
                int alive = Math.max(1, sim.aliveCount());
                int surplus = (int) sim.island.totalMeals(sim.elapsedMinutes) - alive;
                if (surplus > 0) {
                    int levy = Math.min(needy.size(), surplus);
                    double nutrition = levyNutrition(sim, levy);
                    double taken = removeMeals(sim, levy);
                    tributeStore += taken;
                    tributeNutrition += nutrition;
                    tributeCollected += (int) Math.round(taken);
                    spentToday += spendTribute(sim);
                }
            }
        }
        // No return-to-stores: a leftover is a fraction of a meal, and
        // re-pricing it as fruit (30) would destroy the value of a
        // levied meat meal (50). The common store simply holds it until
        // a needy mouth appears.
        if (spentToday > 0) logTributeFed(sim);
    }

    /** Feed the needy from the common store. Returns how many meals were spent.
     *  Each meal feeds its levied nutrition (the average per held meal —
     *  the average is constant across feeds, so the total fed equals the
     *  total levied exactly), +12 blood sugar as a store meal gives. */
    private int spendTribute(Sim sim) {
        if (tributeStore < 1) return 0;
        List<Person> needy = tributeNeedy(sim);
        int spent = 0;
        for (Person p : needy) {
            if (tributeStore < 1) break;
            double gain = Math.min(50, Math.max(0, tributeNutrition / tributeStore));
            tributeStore -= 1;
            tributeNutrition -= gain;
            tributeSpent++;
            spent++;
            p.body.hunger = Body.clamp(p.body.hunger + gain, 0, 100);
            p.body.bloodSugar = Body.clamp(p.body.bloodSugar + 12, 40, 300);
            p.mind.hope = Mind.clamp(p.mind.hope + 1);
        }
        return spent;
    }

    private void logTributeFed(Sim sim) {
        Person carer = null;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 18 && p.activity != Types.Activity.SLEEP) { carer = p; break; }
        }
        if (carer == null) return;
        sim.log(sim.elapsedMinutes, EventLog.FOOD, carer.id, Phrasing.pick(sim, sim.civilizationRng,
                carer.firstName + " saw to it that the common store fed the sick first today.",
                "The common store fed the sick and the old first today, and " + carer.firstName + " carried the shares round.",
                carer.firstName + " handed out the common store's shares — the sick and the elderly ate first, as the council agreed.",
                "From the common store, the sick ate first today. " + carer.firstName + " made sure of it.",
                "The council's share went where it was agreed to go: the sick and the old ate first, and " + carer.firstName + " served it.",
                carer.firstName + " fed the needy from the common store, first before anyone else ate."));
    }

    private void maybeTribute(Sim sim) {
        collectAndSpendTribute(sim);
    }

    // ------------------------------------------------------------ festivals

    /** Staged entry (also used by the probe): hold a festival for this occasion now. */
    public void holdFestival(Sim sim, String occasion) {
        int year = Calendar.yearOf(sim);
        String name;
        if ("solstice-long".equals(occasion)) name = "the Longest Day feast of Year " + year;
        else if ("solstice-short".equals(occasion)) name = "the Shortest Day feast of Year " + year;
        else if ("anniversary".equals(occasion)) name = "the Landfall anniversary feast of Year " + year;
        else name = "the " + occasion + " feast of Year " + year;
        for (Festival f : festivals) if (name.equals(f.name)) return;
        festivals.add(new Festival(name, occasion, sim.elapsedMinutes));
        festivalsHeld = festivals.size();
        lastFestivalName = name;
        for (Person p : sim.people) {
            if (p.alive && !Realism.young(p)) {
                p.mind.morale = Mind.clamp(p.mind.morale + 3);
                p.mind.hope = Mind.clamp(p.mind.hope + 2);
            }
        }
        // The feast eats from the surplus, never from what the camp
        // needs — and a camp living hand-to-mouth still keeps the day:
        // song and dance cost nothing, and a thin feast is still a feast.
        int alive = Math.max(1, sim.aliveCount());
        int surplus = (int) sim.island.totalMeals(sim.elapsedMinutes) - alive;
        int feastMeals = surplus > 1 ? Math.min(2, surplus - 1) : 0;
        if (feastMeals > 0) removeMeals(sim, feastMeals);
        if (feastMeals > 0) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1, Phrasing.pick(sim, sim.civilizationRng,
                    "Today was " + name + " — a feast day, with song and dancing on the sand, and nobody went to bed hungry.",
                    name + " came round, and the camp made a feast of it: singing, dancing, and the best food they had.",
                    "They kept " + name + " the way people keep a feast — with a fire, and songs, and dancing until the dark came down.",
                    name + " was a proper feast day. They sang the old songs and danced on the beach, and for one evening the island felt like home.",
                    "A feast day: " + name + ". They ate together, sang together, and danced barefoot in the firelight.",
                    "They marked " + name + " with a feast — song, dance, and a table laid out on the sand."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1, Phrasing.pick(sim, sim.civilizationRng,
                    "Today was " + name + " — the food was thin, but they kept the day anyway, with song and dancing on the sand.",
                    name + " came round with little to eat, and the camp made a feast of what it had: singing, dancing, and each other.",
                    "They kept " + name + " the way people keep a feast when there is not much to feast on — with a fire, and songs, and dancing until the dark came down.",
                    name + " was a feast day even so. They sang the old songs and danced on the beach, and the thin food did not spoil it.",
                    "A feast day, thin as it was: " + name + ". They sang together and danced barefoot in the firelight, and called it enough.",
                    "They marked " + name + " with what they had — song, dance, and a fire — and it was a feast all the same."));
        }
    }

    private void maybeFestival(Sim sim) {
        int doy = Calendar.dayOfYear(sim);
        String occasion = null;
        if (doy == SOLSTICE_LONG) occasion = "solstice-long";
        else if (doy == SOLSTICE_SHORT) occasion = "solstice-short";
        else if (doy == 0 && sim.dayNumber() >= 365) occasion = "anniversary";
        if (occasion == null) return;
        if (sim.aliveCount() < 4) return;
        if (!sim.civilizationRng.chance(0.8)) return;
        holdFestival(sim, occasion);
    }

    // ------------------------------------------------------------ inequality

    private void maybeResentment(Sim sim) {
        if (laws.isEmpty() && totalShells() < 8) return;
        double median = medianStanding(sim);
        Person top = null;
        double topStanding = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            double s = standingOf(sim, p);
            if (s > topStanding) { topStanding = s; top = p; }
        }
        if (top == null || topStanding - median < RESENTMENT_GAP || shellsOf(top.id) < 8) return;
        // Resentment is a slow burn, not a daily drumbeat: at most one
        // event per fortnight (the draft fired 30+ times a year).
        if (sim.elapsedMinutes - lastResentmentMinute < 14L * Sim.DAY_MINUTES) return;
        double chance = hasTreaty("no-raiding") ? 0.025 : 0.05;
        if (!sim.civilizationRng.chance(chance)) return;
        Person resentful = null;
        double lowStanding = Double.MAX_VALUE;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.id == top.id) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            double s = standingOf(sim, p);
            if (s < lowStanding) { lowStanding = s; resentful = p; }
        }
        if (resentful == null) return;
        resentmentEvents++;
        lastResentfulId = resentful.id;
        lastResentmentMinute = sim.elapsedMinutes;
        resentful.changeAffinity(top.id, -3);
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, resentful.id, Phrasing.pickLogOrNull(sim, sim.civilizationRng,
                resentful.firstName + " counted " + top.firstName + "'s shells again, and counted " + Phrasing.poss(resentful) + " own, and the difference sat badly.",
                resentful.firstName + " is starting to mind how much " + top.firstName + " holds while the rest of them hold so little.",
                "It is hard not to notice: " + top.firstName + " has the shells and the say, and " + resentful.firstName + " has neither. " + resentful.firstName + " noticed.",
                resentful.firstName + " watched " + top.firstName + " count shells by the fire, and wondered when the camp stopped being equal.",
                resentful.firstName + " does not begrudge " + top.firstName + " the work — but the shells pile up in one place, and " + Phrasing.subj(resentful) + " feels it.",
                "The gap is showing now: " + top.firstName + " holds far more than " + resentful.firstName + " does, and " + resentful.firstName + " is not the only one who has noticed."));
    }

    // ------------------------------------------------------------ diplomacy

    private String treatyPartner(Sim sim) {
        for (int id : sim.beyondIsland.arrivals) {
            Person s = sim.getPerson(id);
            if (s != null && s.alive) return s.firstName + " of the far island";
        }
        return "the far island";
    }

    private boolean treatyGate(Sim sim) {
        if (sim.customs.councils <= 0) return false;
        if (sim.beyondIsland.secondIslandSighted) return true;
        if (sim.beyondIsland.farContactMade) return true;
        return !sim.beyondIsland.arrivals.isEmpty();
    }

    /** Staged entry (also used by the probe): sign a treaty of this kind now. */
    public void signTreaty(Sim sim, String kind) {
        if (hasTreaty(kind)) return;
        String partner = treatyPartner(sim);
        treaties.add(new Treaty(kind, partner, sim.elapsedMinutes));
        treatiesSigned = treaties.size();
        String kindWords;
        switch (kind) {
            case "trade": kindWords = "a trade treaty"; break;
            case "no-raiding": kindWords = "a no-raiding treaty"; break;
            case "shared fishing": kindWords = "a shared fishing grounds treaty"; break;
            default: kindWords = "a treaty"; break;
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.civilizationRng,
                "The camp signed " + kindWords + " with " + partner + " — the first agreement the island has ever made with anyone else.",
                "A treaty now stands between the camp and " + partner + ": " + kindWords + ", agreed by the council and kept in words everyone heard.",
                "They have an agreement with " + partner + " now — " + kindWords + " — and the camp spoke of little else that evening.",
                "The council agreed " + kindWords + " with " + partner + ", and it was read out so the whole camp would know the terms.",
                "It is written down now: " + kindWords + " with " + partner + ", the camp's first treaty.",
                "The camp and " + partner + " are bound by " + kindWords + " from today — agreed, witnessed, and remembered."));
    }

    private void maybeTreaty(Sim sim) {
        if (!treatyGate(sim)) return;
        if (treaties.size() >= 3) return;
        if (!sim.civilizationRng.chance(0.03)) return;
        String kind = null;
        if (!hasTreaty("trade")) kind = "trade";
        else if (!hasTreaty("shared fishing")) kind = "shared fishing";
        else if (!hasTreaty("no-raiding")) kind = "no-raiding";
        if (kind != null) signTreaty(sim, kind);
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        if (specialists.containsKey(p.id)) {
            sb.append("Is the camp's ").append(specialists.get(p.id)).append(". ");
        }
        int shells = shellsOf(p.id);
        if (shells == 1) sb.append("Holds 1 shell. ");
        else if (shells > 1) sb.append("Holds ").append(shells).append(" shells. ");
        Person leader = sim.customs.leader(sim);
        if (leader != null && leader.id == p.id) sb.append("Speaks for the camp at the council. ");
        if (!laws.isEmpty()) {
            for (Law l : laws) {
                if (l.writerId == p.id) { sb.append("Wrote ").append(l.name).append(". "); break; }
            }
        }
        if (p.id == lastSchoolTeacherId && lastSchoolMinute >= 0
                && sim.elapsedMinutes - lastSchoolMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Teaches the camp's school. ");
        }
        if (p.id == lastResentfulId && lastResentmentMinute >= 0
                && sim.elapsedMinutes - lastResentmentMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Resents how much more some hold than others. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about the civilization (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (!laws.isEmpty()) sb.append(laws.size()).append(laws.size() == 1 ? " law" : " laws").append(" written. ");
        if (totalShells() > 0) sb.append(totalShells()).append(" shells in the camp. ");
        if (marketTrades > 0) sb.append(marketTrades).append(marketTrades == 1 ? " market trade" : " market trades").append(". ");
        if (!specialists.isEmpty()) sb.append(specialists.size()).append(specialists.size() == 1 ? " specialist" : " specialists").append(" named. ");
        // v2.0 Phase 2b: the school's place, and lasting apprenticeships.
        Types.Place sp = schoolPlace();
        if (sp != null) sb.append("School meets at ").append(placeName(sp)).append(". ");
        int activeAp = activeApprenticeships();
        if (activeAp > 0) sb.append(activeAp).append(activeAp == 1 ? " apprentice" : " apprentices").append(" learning a craft. ");
        if (festivalsHeld > 0) sb.append("Last feast: ").append(lastFestivalName).append(". ");
        if (!treaties.isEmpty()) sb.append(treaties.size()).append(treaties.size() == 1 ? " treaty" : " treaties").append(" signed. ");
        if (tributeCollected > 0) sb.append("The common store has fed the sick ").append(tributeSpent).append(tributeSpent == 1 ? " time. " : " times. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> lw = new ArrayList<>();
        for (Law l : laws) lw.add(l.toJson());
        m.put("laws", lw);
        Map<String, Object> sh = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : shellsHeld.entrySet()) sh.put(String.valueOf(e.getKey()), e.getValue());
        m.put("shellsHeld", sh);
        Map<String, Object> sp = new HashMap<>();
        for (Map.Entry<Integer, String> e : specialists.entrySet()) sp.put(String.valueOf(e.getKey()), e.getValue());
        m.put("specialists", sp);
        List<Object> fv = new ArrayList<>();
        for (Festival f : festivals) fv.add(f.toJson());
        m.put("festivals", fv);
        List<Object> tr = new ArrayList<>();
        for (Treaty t : treaties) tr.add(t.toJson());
        m.put("treaties", tr);
        List<Object> ct = new ArrayList<>();
        ct.addAll(citedTrialKeys);
        m.put("citedTrialKeys", ct);
        m.put("tributeStore", tributeStore);
        m.put("tributeNutrition", tributeNutrition);
        m.put("lastSchoolTeacherId", lastSchoolTeacherId);
        m.put("lastSchoolMinute", lastSchoolMinute);
        // v2.0 Phase 2b: absent in older saves.
        m.put("schoolPlaceOrdinal", schoolPlaceOrdinal);
        List<Object> ap = new ArrayList<>();
        for (Apprenticeship a : apprenticeships) ap.add(a.toJson());
        m.put("apprenticeships", ap);
        m.put("apprenticeshipsFormed", apprenticeshipsFormed);
        m.put("apprenticeshipsCompleted", apprenticeshipsCompleted);
        m.put("lastFestivalName", lastFestivalName);
        m.put("lastResentfulId", lastResentfulId);
        m.put("lastResentmentMinute", lastResentmentMinute);
        m.put("lawsWritten", lawsWritten);
        m.put("marketTrades", marketTrades);
        m.put("festivalsHeld", festivalsHeld);
        m.put("specialistsNamed", specialistsNamed);
        m.put("treatiesSigned", treatiesSigned);
        m.put("marketDays", marketDays);
        m.put("shellsMinted", shellsMinted);
        m.put("schoolSessions", schoolSessions);
        m.put("schoolChildrenTaught", schoolChildrenTaught);
        m.put("apprenticeLessons", apprenticeLessons);
        m.put("tributeCollected", tributeCollected);
        m.put("tributeSpent", tributeSpent);
        m.put("resentmentEvents", resentmentEvents);
        m.put("trialCitations", trialCitations);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        laws.clear();
        for (Object o : Json.list(m, "laws")) {
            if (o instanceof Map) laws.add(Law.fromJson((Map<String, Object>) o));
        }
        shellsHeld.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "shellsHeld").entrySet()) {
            try { shellsHeld.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        specialists.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "specialists").entrySet()) {
            try { specialists.put(Integer.parseInt(e.getKey()), (String) e.getValue()); }
            catch (Exception ignored) {}
        }
        festivals.clear();
        for (Object o : Json.list(m, "festivals")) {
            if (o instanceof Map) festivals.add(Festival.fromJson((Map<String, Object>) o));
        }
        treaties.clear();
        for (Object o : Json.list(m, "treaties")) {
            if (o instanceof Map) treaties.add(Treaty.fromJson((Map<String, Object>) o));
        }
        citedTrialKeys.clear();
        for (Object o : Json.list(m, "citedTrialKeys")) {
            if (o instanceof String) citedTrialKeys.add((String) o);
        }
        tributeStore = Json.num(m, "tributeStore", 0);
        tributeNutrition = Json.num(m, "tributeNutrition", 0);
        lastSchoolTeacherId = Json.integer(m, "lastSchoolTeacherId", -1);
        lastSchoolMinute = Json.lng(m, "lastSchoolMinute", -1);
        // v2.0 Phase 2b: absent in older saves.
        schoolPlaceOrdinal = Json.integer(m, "schoolPlaceOrdinal", -1);
        apprenticeships.clear();
        for (Object o : Json.list(m, "apprenticeships")) {
            if (o instanceof Map) apprenticeships.add(Apprenticeship.fromJson((Map<String, Object>) o));
        }
        apprenticeshipsFormed = Json.integer(m, "apprenticeshipsFormed", 0);
        apprenticeshipsCompleted = Json.integer(m, "apprenticeshipsCompleted", 0);
        lastFestivalName = Json.str(m, "lastFestivalName", "");
        lastResentfulId = Json.integer(m, "lastResentfulId", -1);
        lastResentmentMinute = Json.lng(m, "lastResentmentMinute", -100000);
        lawsWritten = Json.integer(m, "lawsWritten", 0);
        marketTrades = Json.integer(m, "marketTrades", 0);
        festivalsHeld = Json.integer(m, "festivalsHeld", 0);
        specialistsNamed = Json.integer(m, "specialistsNamed", 0);
        treatiesSigned = Json.integer(m, "treatiesSigned", 0);
        marketDays = Json.integer(m, "marketDays", 0);
        shellsMinted = Json.integer(m, "shellsMinted", 0);
        schoolSessions = Json.integer(m, "schoolSessions", 0);
        schoolChildrenTaught = Json.integer(m, "schoolChildrenTaught", 0);
        apprenticeLessons = Json.integer(m, "apprenticeLessons", 0);
        tributeCollected = Json.integer(m, "tributeCollected", 0);
        tributeSpent = Json.integer(m, "tributeSpent", 0);
        resentmentEvents = Json.integer(m, "resentmentEvents", 0);
        trialCitations = Json.integer(m, "trialCitations", 0);
        // A save that predates a field loads with the group unstarted;
        // counters follow the records they count when the record exists.
        if (lawsWritten == 0 && !laws.isEmpty()) lawsWritten = laws.size();
        if (festivalsHeld == 0 && !festivals.isEmpty()) festivalsHeld = festivals.size();
        if (specialistsNamed == 0 && !specialists.isEmpty()) specialistsNamed = specialists.size();
        if (treatiesSigned == 0 && !treaties.isEmpty()) treatiesSigned = treaties.size();
    }
}

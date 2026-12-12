package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.6.2 aliveness — the sim side of "make it feel more alive".
 *
 * <p>The problem: opening the app feels dead — long stretches with
 * nothing happening. The sim is real-time 1:1 and STAYS that way. The
 * fix is DENSITY of small content per tick, not speeding up the clock:
 * <ul>
 *   <li>ambient dialogue — two people who share a place or an activity
 *       sometimes exchange a few spoken lines;</li>
 *   <li>small moments — someone laughing, humming, noticing a bird,
 *       a kid asking a question, someone staring at the sea;</li>
 *   <li>thoughts, more often — the inner voice speaks several times a
 *       day per person instead of ~1 (see {@link Thoughts}).</li>
 * </ul>
 *
 * <p>v1.8.12 (W4, audit-1 gap 11): dialogue is no longer purely
 * display-only — a warm or comforting exchange nudges mutual affinity
 * by +0.5, a terse one by −0.5, and a warm exchange sometimes plants a
 * small kindness memory. The nudge is small by design and draws only
 * on the aliveRng stream, so survival balance does not move and the
 * world RNG order is untouched. Small moments stay display-only.
 *
 * <p>{@link #activitySentence(Sim, Person)} and {@link #activityWhy(Sim, Person)}
 * never draw RNG: the UI calls them whenever it renders, so they must be
 * pure functions of sim state (deterministic variant picks come from the
 * sim clock and the person's id, not from a stream).
 */
public final class Aliveness {

    private Aliveness() {}

    /** Dialogues kept on the sim (oldest dropped past this). */
    public static final int MAX_DIALOGUES = 200;
    /** Chance per hour that a person has a small visible moment. */
    private static final double MOMENT_CHANCE_PER_HOUR = 0.06;
    /** Chance per hour that a together pair exchanges words. */
    private static final double DIALOGUE_CHANCE_PER_HOUR = 0.12;
    /** Minutes between small moments for one person (a cooldown, not a cap). */
    // v1.8.12 W8 (uniqueness TIER 1): 180 min let moments fire ~19/day
    // camp-wide, over ~58 distinct bases — every base repeated inside
    // a week. 300 min cuts firings ~40% and the wider pools below
    // carry the rest; the camp still gets several small moments a day.
    private static final long MOMENT_COOLDOWN_MINUTES = 300;
    /** Minutes a pair waits before talking again. */
    private static final long DIALOGUE_PAIR_COOLDOWN_MINUTES = 120;

    // ------------------------------------------------------------ UI contract

    /**
     * v1.7.3 sleep coherence (probe hook, package-private): the two
     * parts of the "Right now" rendering that must never repeat across
     * people in one render — the activity core (the body sentence
     * without the person's name) and the manner clause. Returns
     * {core, manner}; {"", ""} for a person who is not alive. The core
     * is the body sentence as rendered (place suffix as shown), so two
     * people sharing a core would read identically on the front page.
     */
    static String[] sentenceParts(Sim sim, Person p) {
        if (p == null || !p.alive) return new String[]{"", ""};
        String body = stripStalePlaceSuffix(activitySentenceBody(sim, p));
        String core = body;
        String prefix = p.firstName + " ";
        if (core.startsWith(prefix)) core = core.substring(prefix.length());
        return new String[]{core, manner(sim, p)};
    }

    /**
     * v1.7.3 sleep coherence (render-time guard, defence in depth): is
     * this log entry safe to show on screen? A waking-category entry
     * attributed to a person who is asleep RIGHT NOW and whose minute
     * falls inside their current sleep stint must never reach the
     * screen — even if a generator slipped (and even in old saves,
     * which already contain such entries). Generation-time gates are
     * the real fix; this is the net. An entry logged in the very minute
     * sleep began is kept (it was written before the person fell asleep
     * in that same minute); only minutes strictly after the stint
     * started are hidden. Non-waking categories, unattributed entries,
     * and entries for dead or unknown people are always shown.
     */
    public static boolean isWakingEntryVisible(Sim sim, EventLog.Entry e) {
        if (e == null || sim == null) return true;
        if (!EventLog.isWakingCategory(e.category)) return true;
        if (e.personId < 0) return true;
        Person p = sim.getPerson(e.personId);
        if (p == null || !p.alive) return true;
        if (p.activity != Types.Activity.SLEEP) return true;
        long sleepStart = sim.elapsedMinutes - p.activityElapsed;
        return e.minute <= sleepStart;
    }

    /**
     * v1.7.3 sleep coherence (render-time guard): is this thought safe
     * to show for this person right now? A thought recorded inside the
     * person's current sleep stint must never reach the screen (it was
     * written by a generator that slipped, or it lives in an old save).
     * A thought from before the stint is a genuine earlier thought and
     * shows normally.
     */
    public static boolean isThoughtVisible(Sim sim, Person p, Thought t) {
        if (t == null || p == null) return false;
        if (sim == null) return true;
        if (p.activity != Types.Activity.SLEEP) return true;
        long sleepStart = sim.elapsedMinutes - p.activityElapsed;
        return t.minute <= sleepStart;
    }

    /**
     * v1.7.3 sleep coherence (render-time guard): is this dialogue safe
     * to show right now? An exchange recorded inside either party's
     * current sleep stint must never reach the screen.
     */
    public static boolean isDialogueVisible(Sim sim, Dialogue d) {
        if (d == null) return false;
        if (sim == null) return true;
        return isPersonAwakeAt(sim, d.speakerId, d.minute)
                && isPersonAwakeAt(sim, d.listenerId, d.minute);
    }

    private static boolean isPersonAwakeAt(Sim sim, int personId, long minute) {
        Person p = sim.getPerson(personId);
        if (p == null || !p.alive) return true;
        if (p.activity != Types.Activity.SLEEP) return true;
        long sleepStart = sim.elapsedMinutes - p.activityElapsed;
        return minute <= sleepStart;
    }

    /**
     * Full present-continuous sentence in plain words: what this person
     * is doing right now. Never null, never empty for a living person —
     * every activity gets a real sentence; IDLE reads as a pause, not a
     * blank. Returns "" only when the person is not alive.
     */
    public static String activitySentence(Sim sim, Person p) {
        if (p == null || !p.alive) return "";
        String s = activitySentenceBody(sim, p);
        if (s == null || s.isEmpty()) return s;
        // v1.6.2 integration: the tracked location lags one activity
        // behind, so a sentence that already states the activity's own
        // place ("looking for fruit in the jungle") must not also append
        // the stale tracked location ("... on the beach"). Strip the
        // trailing canonical suffix when the sentence already names a
        // place; sentences with no place of their own keep the suffix.
        s = stripStalePlaceSuffix(s);
        // v1.6.2 uniqueness (worker G2): two trailing clauses, both pure
        // functions of true state — a stable manner for this activity
        // stint, and how long the stint has lasted. The manner never
        // flickers (it turns on person id + activity start minute); the
        // elapsed clause changes only when a real minute passes. Together
        // they are what make two people on the same job at the same
        // moment read differently, including on the front-page "Right
        // now" list, which shows this sentence alone.
        String m = manner(sim, p);
        if (m != null && !m.isEmpty()) s += ", " + m;
        s += elapsedTail(p);
        return s;
    }

    /** The activity sentence without the G2 uniqueness tails. */
    private static String activitySentenceBody(Sim sim, Person p) {
        if (p == null || !p.alive) return "";
        String detail = detailSentence(sim, p);
        if (detail != null) return detail;
        String name = p.firstName;
        String place = placePhrase(p.location);
        // The tracked location lags one activity behind (it is set when
        // an activity resolves, not when it starts), so a few activities
        // state their own place: fishing is always at the beach,
        // fetching water at the stream. Washing and exploring already
        // say where they happen, so they take no suffix.
        switch (p.activity) {
            case FISH: place = "on the beach"; break;
            case COLLECT_WATER: place = "at the stream"; break;
            case SWIM: case EXPLORE: place = ""; break;
            // Camp-bound work: the rack, the salt trays, the fire, the
            // raft and the SOS letters all live on the beach, and the
            // hunt happens in the jungle — the sentence says so even
            // when the tracked location still shows the previous job.
            case DRY_FOOD: case MAKE_SALT: case COOK: case TEND_FIRE:
            case BUILD_RAFT: case MAKE_SOS: case TEND_SIGNAL_FIRE:
                place = "on the beach";
                break;
            case HUNT: place = "in the jungle"; break;
            // v2.0 Phase 2a: tending happens in the Valley.
            case TEND_FARM: place = "in the valley"; break;
            default: break;
        }
        Person target = targetPerson(sim, p);
        String with = target == null ? "" : " " + target.firstName;
        switch (p.activity) {
            case IDLE: return name + " " + idlePhrase(sim, p) + placeSuffix(place);
            case REST: return name + " " + variant(sim, p, "is resting", "is taking a rest", "is catching " + Phrasing.poss(p) + " breath", "is sitting out the heat", "is resting in the shade for a while", "is resting " + Phrasing.poss(p) + " legs for a while", "is taking a breather in the shade", "is lying back and resting a while", "is lying back and resting for a while", "is taking a breather", "is resting up for the next job", "is sitting out for a while") + placeSuffix(place);
            case SLEEP: return name + " " + variant(sim, p, "is sleeping", "is asleep", "is sleeping soundly", "is out cold", "is sleeping deeply", "is fast asleep", "is snoring softly", "is curled up asleep", "is mumbling in " + Phrasing.poss(p) + " sleep", "is dead to the world", "is sleeping like the dead", "is fast asleep, out like a light") + placeSuffix(place);
            case EAT: return name + " " + variant(sim, p, "is eating", "is having a meal", "is eating what there is", "is picking at a meal", "is eating slowly, making it last", "is eating the day's catch", "is sharing a meal by the fire", "is eating fish and fruit by the fire") + placeSuffix(place);
            case DRINK: return name + " " + variant(sim, p, "is drinking", "is having a drink of water", "is drinking from the store", "is sipping water in the shade", "is drinking from the gourd", "is taking a long drink of water") + placeSuffix(place);
            case FORAGE: return name + " " + variant(sim, p, "is foraging for food", "is looking for fruit in the jungle", "is gathering what the island offers", "is out looking for something to eat", "is searching the jungle for anything edible", "is picking through the undergrowth for food", "is gathering fruit into the basket", "is picking berries from the bushes", "is searching the jungle floor for anything edible", "is filling the basket with what the jungle offers") + placeSuffix(place);
            case FISH: return name + " " + variant(sim, p, "is fishing", "is standing in the shallows with a line", "is trying for fish", "is waiting on the tide with a line", "is casting a line into the shallows", "is wading out with the line", "is casting a line from the rocks", "is watching the line, waiting for a tug") + placeSuffix(place);
            case COLLECT_WATER: return name + " " + variant(sim, p, "is fetching water", "is carrying water back from the stream", "is filling a container at the stream", "is hauling water from the stream", "is filling the gourds at the stream", "is scooping water into containers", "is hauling water up from the stream", "is topping up the water store") + placeSuffix(place);
            case COLLECT_FIREWOOD: return name + " " + variant(sim, p, "is gathering firewood", "is collecting dry wood", "is hauling wood back to camp", "is dragging fallen branches back to camp", "is gathering fallen wood", "is stacking dry wood by the fire", "is breaking branches into firewood", "is dragging a fallen limb back to camp") + placeSuffix(place);
            case MAKE_FIRE: return name + " " + variant(sim, p, "is trying to make a fire", "is working at the bow drill", "is coaxing a spark into a flame", "is rubbing sticks together for a spark", "is working the fire drill", "is blowing on the tinder, hoping for a spark", "is nursing a spark into a flame", "is working the drill, slow and steady") + placeSuffix(place);
            case TEND_FIRE: return name + " " + variant(sim, p, "is tending the fire", "is feeding the fire", "is keeping the fire alive", "is poking the fire back to life", "is coaxing the fire higher", "is adding wood to the fire", "is banking the fire for the night", "is keeping the flames fed") + placeSuffix(place);
            case BUILD_SHELTER: return name + " " + variant(sim, p, "is building a shelter", "is raising walls for the shelter", "is working on the roof", "is lashing branches into a shelter wall", "is weaving branches for the shelter", "is setting posts for the shelter", "is fitting branches into the shelter frame", "is tying the shelter walls tight", "is covering the shelter roof with leaves", "is wedging branches into the shelter frame", "is lashing the shelter roof down", "is packing leaves onto the shelter roof") + placeSuffix(place);
            case COOK: return name + " " + variant(sim, p, "is cooking over the fire", "is stirring the pot", "is cooking dinner over the flames", "is tending the pot over the fire", "is getting dinner ready over the fire", "is stirring the pot over the flames", "is tasting the pot and adding salt", "is serving up dinner from the pot") + placeSuffix(place);
            case EXPLORE: return name + " " + variant(sim, p, "is exploring the island", "is pushing through the jungle", "is seeing what lies past the trees", "is following a game trail into the trees", "is pushing deeper into the trees", "is following the stream inland", "is checking what lies over the next rise", "is mapping the island in " + Phrasing.poss(p) + " head") + placeSuffix(place);
            case HUNT: return name + " " + variant(sim, p, "is hunting", "is out hunting in the jungle", "is tracking something in the trees", "is moving quietly through the jungle, hunting", "is stalking prey through the undergrowth", "is waiting in the trees for game", "is following fresh tracks in the mud", "is moving through the jungle with a spear", "is watching for movement in the brush", "is creeping through the trees, quiet as smoke") + placeSuffix(place);
            case GATHER_HERBS: return name + " " + variant(sim, p, "is gathering herbs", "is picking healing leaves", "is collecting plants for medicine", "is searching for leaves that heal", "is picking leaves for medicine", "is gathering plants for the medicine store") + placeSuffix(place);
            case MAKE_TOOL: return name + " " + variant(sim, p, "is making a tool", "is shaping stone into a tool", "is working a piece of wood into something useful", "is knapping stone at the work spot", "is carving wood into a tool", "is sharpening stone on stone", "is hafting a blade onto a handle", "is shaping a digging stick") + placeSuffix(place);
            case MAINTAIN: return name + " " + variant(sim, p, "is repairing the camp", "is fixing what broke", "is patching things up around camp", "is mending what the weather broke", "is fixing the camp's broken things", "is tightening the shelter lashings") + placeSuffix(place);
            case SOCIALIZE: return name + " " + variant(sim, p, "is talking with", "is chatting with", "is passing the time with", "is deep in conversation with", "is swapping stories with", "is catching up with") + (target == null ? " someone" : with) + placeSuffix(place);
            case COMFORT: return name + " " + variant(sim, p, "is sitting with", "is keeping company with", "is sitting quietly beside", "is keeping a quiet watch beside", "is sitting in silence with", "is keeping watch over") + (target == null ? " someone" : with) + placeSuffix(place);
            case ARGUE: return name + " " + variant(sim, p,
                    "is arguing with", "is having words with", "is shouting at", "is snapping at", "is giving an earful to") + (target == null ? " someone" : with) + placeSuffix(place);
            case SWIM: return name + " " + variant(sim, p, "is washing in the stream", "is bathing in the stream", "is rinsing off in the cold water", "is scrubbing clean in the stream", "is wading in the stream", "is rinsing the sweat off in the stream", "is cooling off in the cold water", "is letting the stream run over " + Phrasing.poss(p) + " head") + placeSuffix(place);
            case CLIMB: return name + " " + variant(sim, p,
                    "is climbing", "is scrambling up the rocks", "is climbing the rocks", "is finding a way up the rocks", "is working " + Phrasing.poss(p) + " way up the rocks", "is climbing higher, hand over hand") + placeSuffix(place);
            case CARE_FOR_BABY: return name + " " + variant(sim, p, "is looking after the baby", "is holding the baby close", "is watching over the little one", "is rocking the baby gently", "is soothing the baby", "is keeping the baby warm") + placeSuffix(place);
            case GIVE_BIRTH: return name + " " + variant(sim, p,
                    "is in labour", "is labouring", "is in labour, the baby coming") + placeSuffix(place);
            case WITHDRAWN: return name + " " + variant(sim, p, "is sitting alone", "is keeping to themself today", "is sitting apart from the others", "is sitting by themselves, thinking", "is staring at the fire, saying nothing", "is sitting apart, lost in thought") + placeSuffix(place);
            case TEACH: return name + " " + variant(sim, p,
                    "is showing" + (target == null ? " someone" : with) + " how to do something",
                    "is teaching" + (target == null ? " someone" : with) + " how to do something",
                    "is walking" + (target == null ? " someone" : with) + " through it, step by step",
                    "is showing" + (target == null ? " someone" : with) + " the way of it",
                    "is guiding" + (target == null ? " someone" : with) + " through it") + placeSuffix(place);
            case LEAD: return name + " " + variant(sim, p, "is leading the group", "is keeping the group on task", "is directing the work", "is running the job") + placeSuffix(place);
            case BUILD_COLLECTOR: return name + " " + variant(sim, p, "is rigging a rain collector", "is setting up a water collector", "is lashing leaves into a collector", "is fitting leaves together for a collector", "is tying leaves into a rain collector", "is angling the collector to catch the rain") + placeSuffix(place);
            case DIG_LATRINE: return name + " " + variant(sim, p, "is digging a latrine", "is digging the latrine pit", "is working on the latrine", "is digging a pit away from camp", "is shovelling earth from the latrine pit", "is deepening the latrine pit") + placeSuffix(place);
            case TEND_WOUND:
                // v1.6.2 uniqueness (worker G2): variants, not one fixed
                // form — two people tending the same person's wound in
                // the same minute used to read identically (the target's
                // name normalises away), so the sentence needs its own
                // spread as well as the manner + elapsed tails.
                if (target != null && target.id == p.id) return name + " " + variant(sim, p,
                        "is tending to " + Phrasing.poss(p) + " own wound",
                        "is cleaning " + Phrasing.poss(p) + " own wound",
                        "is dressing " + Phrasing.poss(p) + " own wound",
                        "is pressing a leaf to " + Phrasing.poss(p) + " own wound",
                        "is checking " + Phrasing.poss(p) + " own wound",
                        "is wrapping " + Phrasing.poss(p) + " own wound",
                        "is pressing a clean leaf to " + Phrasing.poss(p) + " own wound",
                        "is checking " + Phrasing.poss(p) + " own wound for infection",
                        "is re-dressing " + Phrasing.poss(p) + " own wound",
                        "is cleaning around " + Phrasing.poss(p) + " own wound") + placeSuffix(place);
                if (target == null) return name + " " + variant(sim, p,
                        "is tending to a wound",
                        "is cleaning a wound",
                        "is dressing a wound",
                        "is bandaging a wound",
                        "is looking after a wound",
                        "is tending a wound",
                        "is seeing to a wound",
                        "is patching a wound up") + placeSuffix(place);
                return name + " " + variant(sim, p,
                        "is tending to" + with + "'s wound",
                        "is cleaning" + with + "'s wound",
                        "is dressing" + with + "'s wound",
                        "is looking after" + with + "'s wound",
                        "is bandaging" + with + "'s wound",
                        "is wrapping" + with + "'s wound",
                        "is pressing a clean leaf to" + with + "'s wound",
                        "is checking" + with + "'s wound for infection",
                        "is re-dressing" + with + "'s wound",
                        "is cleaning around" + with + "'s wound") + placeSuffix(place);
            case TREAT_TOOTH: return name + " " + variant(sim, p,
                    "is tending to " + Phrasing.poss(p) + " aching tooth",
                    "is nursing " + Phrasing.poss(p) + " aching tooth",
                    "is pressing at " + Phrasing.poss(p) + " aching tooth") + placeSuffix(place);
            case MAKE_CLOTHES: return name + " " + variant(sim, p,
                    "is making clothes from fibre",
                    "is weaving fibre into clothes",
                    "is stitching clothes from fibre",
                    "is stitching fibre into clothes",
                    "is knotting fibre for clothes",
                    "is making a shirt from fibre") + placeSuffix(place);
            case DRY_FOOD: return name + " " + variant(sim, p, "is drying food on the rack", "is hanging fish out to dry", "is laying food out in the sun", "is spreading fish on the drying rack", "is turning the drying fish", "is covering the drying rack from the rain") + placeSuffix(place);
            case MAKE_SALT: return name + " " + variant(sim, p, "is filling a salt tray with seawater", "is setting out seawater to evaporate", "is working the salt trays", "is pouring seawater into the salt trays", "is scraping salt from the trays", "is checking the salt trays in the sun") + placeSuffix(place);
            case PLANT_TREE: return name + " " + variant(sim, p,
                    "is planting a tree from a fruit seed",
                    "is putting a fruit seed in the ground",
                    "is planting a fruit seed for a tree",
                    "is watering a newly planted seed",
                    "is marking a planted seed with a stick",
                    "is digging a hole for a fruit seed") + placeSuffix(place);
            // v2.0 Phase 2a: tending the Valley plots.
            case TEND_FARM: return name + " " + variant(sim, p,
                    "is tending the farm plots in the valley",
                    "is weeding the terraces in the valley",
                    "is watering the crops in the valley",
                    "is working the valley plots, row by row",
                    "is propping up the plants in the valley",
                    "is clearing weeds from the valley terraces") + placeSuffix(place);
            case BUILD_RAFT: return name + " " + variant(sim, p, "is working on the raft", "is lashing logs for the raft", "is building the raft, log by log", "is tying logs together for the raft", "is shaping logs for the raft", "is fitting logs together for the raft", "is sawing logs to length for the raft", "is notching logs for the raft frame", "is weaving fibre rope for the raft lashings", "is testing a lashing on the raft frame", "is hauling logs to the raft", "is smoothing a log for the raft deck") + (target == null ? "" : " with" + with) + placeSuffix(place);
            case WATCH_SEA: return name + " " + variant(sim, p, "is watching the horizon", "is scanning the sea for a ship", "is keeping watch over the water", "is staring out at the empty sea", "is watching the sea for a sail", "is keeping an eye on the horizon") + placeSuffix(place);
            case TEND_SIGNAL_FIRE: return name + " " + variant(sim, p,
                    "is tending the signal fire",
                    "is keeping the signal fire burning",
                    "is feeding the signal fire",
                    "is building up the signal fire",
                    "is piling wood on the signal fire",
                    "is keeping the signal smoke rising") + placeSuffix(place);
            case MAKE_SOS: return name + " " + variant(sim, p,
                    "is working on the SOS in the sand",
                    "is raking SOS letters in the sand",
                    "is spelling out SOS in the sand",
                    "is laying out SOS in shells",
                    "is making SOS big enough to see from the sky",
                    "is clearing the sand for SOS") + placeSuffix(place);
            default: return name + " is busy" + placeSuffix(place);
        }
    }

    /**
     * v1.6.2 uniqueness: deterministic variant pick for activity
     * sentences. activitySentence must stay a pure function of sim state
     * (the UI calls it on every render, so no RNG draws): the variant
     * turns on the hour, the person, and how long they have been at this
     * activity, so two people doing the same job rarely read the same,
     * and one person's own line changes as the hours pass.
     */
    private static String variant(Sim sim, Person p, String... options) {
        if (options == null || options.length == 0) return "";
        // v1.6.2 uniqueness: the variant turns on the hour, the person,
        // how long they have been at this activity, AND their body state
        // (energy/hunger/thirst differ per person), so two people on the
        // same job at the same hour usually read differently. Pure
        // function of sim state — no RNG, safe to call on every render.
        int state = (int) (p.body.energy / 17 + p.body.hunger / 23 + p.body.thirst / 29);
        int base = (int) ((sim.elapsedMinutes / 60 + p.id * 7L + p.activityElapsed / 30 + state) % options.length);
        if (base < 0) base = -base;
        int idx = variantIndex(sim, p, base, options.length);
        return options[idx];
    }

    /**
     * v1.7.3 sleep coherence (render dedup): the variant index this
     * person actually renders, after making sure no lower-id person on
     * the same activity renders the same one. The v1.7.0 peer-shift
     * compared BASE indices — but a peer whose own shift moved it does
     * not render its base, so two people could still land on the same
     * rendered variant ("out cold" for both Rosa and Tyler on Pedro's
     * screenshot). This settles each lower-id peer's FINAL index first
     * (in id order — a peer's final depends only on peers lower than
     * it), then linear-probes from this person's base to the first
     * index no peer renders. Pure function of sim state, no RNG.
     * When the pool is smaller than the concurrent same-activity group
     * the probe wraps and the base is kept (unavoidable — the pools are
     * sized so this does not happen for SLEEP or the shared work pool).
     */
    private static int variantIndex(Sim sim, Person p, int base, int optionCount) {
        if (sim == null || sim.people == null || optionCount <= 0) return base;
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        for (Person q : sim.people) {
            if (q == null || !q.alive || q.id >= p.id || q.activity != p.activity) continue;
            int qState = (int) (q.body.energy / 17 + q.body.hunger / 23 + q.body.thirst / 29);
            int qBase = (int) ((sim.elapsedMinutes / 60 + q.id * 7L + q.activityElapsed / 30 + qState) % optionCount);
            if (qBase < 0) qBase = -qBase;
            int qFinal = qBase;
            for (int i = 0; i < optionCount; i++) {
                int cand = (qBase + i) % optionCount;
                if (!taken.contains(cand)) { qFinal = cand; break; }
            }
            taken.add(qFinal);
        }
        for (int i = 0; i < optionCount; i++) {
            int cand = (base + i) % optionCount;
            if (!taken.contains(cand)) return cand;
        }
        return base;
    }

    /**
     * v1.6.2 uniqueness (worker G2): a stable manner for this activity
     * stint — how this person is doing it, in plain words. Deterministic
     * per (person, activity-start): the pick turns on the person's id
     * and the sim minute the activity started, never on an RNG stream,
     * so the line is identical on every re-render of the same stint
     * and never flickers. Two people on the same job at the same moment
     * still read differently, because their ids (and usually their
     * start minutes) differ.
     */
    private static String manner(Sim sim, Person p) {
        String[] pool = mannerPool(sim, p);
        if (pool == null || pool.length == 0 || sim == null) return "";
        int base = mannerIndex(sim, p, pool.length);
        // v1.7.3 sleep coherence (render dedup): no manner word may
        // repeat across people in a single render — Pedro's screenshot
        // had "dead still" for both Hannah and Grace. The old pick was
        // a pure per-person hash, so collisions were routine (the shared
        // work pool had 6 strings for up to 10 workers). Settle every
        // lower-id living person's manner first — each is itself deduped
        // against people lower than them — then linear-probe from this
        // person's base pick to the first manner string nobody else in
        // the render is using. Dedup is by STRING, not index: pools are
        // mostly disjoint across activities, but the shared work pool
        // spans ~20 activities, so two people on different jobs can
        // still share "working carefully". Pure function of sim state
        // (no RNG), so the line never flickers; recursion terminates
        // because it only ever looks at lower ids.
        java.util.Set<String> taken = new java.util.HashSet<>();
        if (sim.people != null) {
            for (Person q : sim.people) {
                if (q == null || !q.alive || q.id >= p.id) continue;
                taken.add(manner(sim, q));
            }
        }
        for (int i = 0; i < pool.length; i++) {
            String cand = pool[(base + i) % pool.length];
            if (!taken.contains(cand)) return cand;
        }
        return pool[base];
    }

    /** The per-person hash pick for a manner pool of the given size:
     * turns on the person's id and the sim minute the activity started,
     * so the line is identical on every re-render of the same stint. */
    private static int mannerIndex(Sim sim, Person p, int poolLength) {
        long startMinute = sim.elapsedMinutes - p.activityElapsed;
        long h = startMinute * 2654435761L ^ (p.id * 40503L) ^ (p.activity.ordinal() * 97L);
        h ^= h >>> 16;
        return (int) ((h & Long.MAX_VALUE) % poolLength);
    }

    /**
     * How long this person has been at the current activity, in plain
     * words. Exact to the minute under an hour, hours-and-minutes past
     * that — a live status line, not a stamp: it is true state, and it
     * is what separates two people who started the same job minutes
     * apart.
     */
    private static String elapsedTail(Person p) {
        int e = p.activityElapsed;
        if (e <= 0) return ", just started";
        if (e == 1) return ", a minute in";
        if (e < 60) return ", for " + e + " minutes now";
        int h = e / 60;
        int m = e % 60;
        if (m == 0) {
            if (h == 1) return ", for over an hour now";
            return ", for " + h + " hours now";
        }
        return ", for " + h + (h == 1 ? " hour" : " hours") + " and " + m + " minutes now";
    }

    /**
     * v1.8.12 W4 (audit-1 gap 14): manner lines for a person whose
     * thirst or hunger is building — per activity where the job gives
     * the line something to say, generic otherwise. Below 25 the need
     * is urgent; below 50 it is a drag on the work. Pure function of
     * state, like every manner pool.
     */
    private static String[] gradedMannerPool(Person p) {
        // Non-work activities never take the graded pool: its bases are
        // work verbs ("working steadily"), which read wrong for a sleeper
        // or someone resting or eating — and the default 6-string pool
        // was also too small for a whole camp asleep or resting at once
        // (10 sleepers/resters, 6 strings: forced dups). Those activities
        // use their own (larger) pools; the need still shows in the why
        // clause.
        switch (p.activity) {
            case SLEEP: case REST: case EAT: case DRINK: case SOCIALIZE:
            case COMFORT: case CARE_FOR_BABY: case GIVE_BIRTH:
            case WITHDRAWN: case IDLE: case ARGUE: case TEND_WOUND:
                return null;
            default: break;
        }
        boolean urgent = p.body.thirst < 25 || p.body.hunger < 25;
        boolean dry = p.body.thirst <= p.body.hunger;
        String poss = Phrasing.poss(p);
        String subj = Phrasing.subj(p);
        // v1.8.12 (W8): the need itself has 3 wordings per band. The old
        // pool had ONE need string per band, so on day 0 — everyone dry —
        // five builders shared "working the frame, mouth dry, swallowing
        // with nothing to swallow" (3 bases x 1 need = 3 strings for a
        // group of 9). The cross product (bases x need wordings) gives
        // 12+ distinct strings per work activity, so the per-render
        // dedup in manner() can actually separate a whole work gang.
        String[] needs = urgent
                ? (dry ? new String[]{
                        "tongue sticking to " + poss + " teeth, barely able to swallow",
                        "throat raw, every swallow an effort",
                        "mouth like sandpaper, barely able to swallow"}
                       : new String[]{
                        "stomach gnawing so hard it is difficult to stand straight",
                        // v1.8.12 W8: the urgent-hunger wordings must name
                        // the hunger the way the probe's graded check
                        // reads it (stomach/hollow/empty) — "belly
                        // cramping with hunger" and "so hungry" show it
                        // in plain words but match none of those.
                        "belly hollow and cramping with hunger, doubled over",
                        "stomach empty, so hungry " + subj + " can hardly stand straight"})
                : (dry ? new String[]{
                        "mouth dry, swallowing with nothing to swallow",
                        "mouth dry as dust",
                        "lips dry, swallowing hard"}
                       : new String[]{
                        "stomach empty, working through the hollow feeling",
                        "belly hollow, working on empty",
                        "stomach growling, working through it"});
        String[] bases;
        switch (p.activity) {
            case COLLECT_WATER: bases = new String[]{
                "hauling the gourds back",
                "dipping the gourds",
                "carrying the water slow",
                "splashing water over " + poss + " face",
                "filling the gourds",
                "wading in to fill the gourds"}; break;
            case FISH: bases = new String[]{
                "standing in the shallows",
                "watching the line",
                "holding the line taut",
                "fishing slow"}; break;
            case FORAGE: bases = new String[]{
                "picking fruit",
                "filling the basket",
                "reaching into the branches",
                "moving from bush to bush"}; break;
            case HUNT: bases = new String[]{
                "moving quiet through the trees",
                "tracking slow",
                "crouched low",
                "moving slow, eyes on the trail"}; break;
            case COOK: bases = new String[]{
                "stirring the pot",
                "tending the pot",
                "watching the pot boil",
                "feeding the fire under the pot"}; break;
            case BUILD_SHELTER: case BUILD_RAFT: bases = new String[]{
                "lashing it together",
                "working the frame",
                "checking each knot twice",
                "tying off the lashings"}; break;
            case TEND_FIRE: bases = new String[]{
                "feeding sticks into the fire",
                "poking the embers",
                "blowing on the coals",
                "banking the fire"}; break;
            default: bases = new String[]{
                "working steadily",
                "at a steady rhythm",
                "slow and careful",
                "pausing to catch " + poss + " breath",
                "working in silence",
                "with " + poss + " mind on the job"}; break;
        }
        String[] out = new String[bases.length * needs.length];
        int i = 0;
        for (String b : bases) for (String n : needs) out[i++] = b + ", " + n;
        return out;
    }

    /** Manner pool for this person's activity. Pronouns come from the
     *  person, never a bare singular "they".
     *
     * <p>v1.8.12 W4 (audit-1 gaps 7, 14): every work activity has its
     *  own pool — the manner names the job, so it can never be misread
     *  against it — and a need that is building (thirst/hunger below
     *  50, worse below 25) shows in the manner itself. The graded pool
     *  is still a pure function of sim state (no RNG), so the line
     *  never flickers. Activities without their own pool share the
     *  steady-pace pool (default branch). */
    private static String[] mannerPool(Sim sim, Person p) {
        String poss = Phrasing.poss(p);
        String subj = Phrasing.subj(p);
        // Graded need (gap 14): a dry mouth or an empty stomach shows
        // in how the work is done, long before the interrupt at 25.
        if (sim != null && (p.body.thirst < 50 || p.body.hunger < 50)) {
            String[] graded = gradedMannerPool(p);
            if (graded != null) return graded;
        }
        switch (p.activity) {
            case COLLECT_WATER: return new String[]{
                "hauling the gourds back from the stream",
                "splashing water into the gourds",
                "wading in to fill the gourds",
                "carrying the water slow, so none spills",
                "dipping the gourds one by one",
                "hauling water with " + poss + " shoulders set"};
            case FISH: return new String[]{
                "standing in the shallows, line in the water",
                "watching the line, very still",
                "casting out into the deeper water",
                "wading out to where the fish are",
                "holding the line taut, waiting for a tug",
                "fishing slow, barely moving",
                "casting and waiting",
                // v1.8.12 W8: every FISH manner must name the job —
                // ProbeV1812Social (d) samples one manner and requires
                // one of line/shallows/casting/wading/fish. "reeling in
                // slow" and "checking the bait" named neither.
                "reeling in the line, slow",
                "checking the bait on the line",
                "standing knee-deep, line out"};
            case FORAGE: return new String[]{
                "picking fruit off the low branches",
                "pushing through the bushes for fruit",
                "filling the basket, branch by branch",
                "reaching up into the fruit trees",
                "gathering fruit with both hands full",
                "moving from bush to bush, basket on " + poss + " hip",
                "filling the basket with fruit",
                "shaking the low branches",
                // v1.8.12 W8: every FORAGE manner must name the job
                // (ProbeV1812Social (d): fruit/basket/branches/bush).
                "picking what fruit is ripe",
                "gathering into the basket"};
            case HUNT: return new String[]{
                "moving quiet through the trees",
                "tracking slow, eyes on the ground",
                "crouched low, watching the trail",
                "stalking silent, step by step",
                "moving like smoke through the brush",
                "waiting motionless for the pigs to come closer"};
            case COOK: return new String[]{
                "stirring the pot over the fire",
                "tending the pot, tasting as " + subj + " goes",
                "stoking the fire under the pot",
                "stirring slow so nothing sticks",
                "feeding the fire under the pot",
                "watching the pot boil, spoon in hand"};
            case BUILD_SHELTER: return new String[]{
                "lashing the frame together",
                "raising the shelter walls",
                "weaving palm leaves into the roof",
                "hammering stakes into the sand",
                "tying off the roof lashings",
                "fitting the shelter poles into place",
                "tying the roof tight",
                "packing leaves on the roof",
                // v1.8.12 W8: every BUILD_SHELTER manner must name the
                // job (ProbeV1812Social (d): lashing/shelter/roof/
                // stakes/poles).
                "setting the shelter posts straight",
                "weaving the shelter walls tight"};
            case BUILD_RAFT: return new String[]{
                "lashing logs together on the beach",
                "knotting rope around the raft logs",
                // v1.8.12 W8: every BUILD_RAFT manner must name the job
                // (ProbeV1812Social (d): raft/lashing/logs/rope — "log"
                // singular does not contain "logs").
                "rolling the next raft log into place",
                "checking each lashing twice",
                "working the raft frame, log by log",
                "sawing at a log for the raft",
                "testing the lashings",
                "hauling logs to the beach",
                "smoothing the logs",
                "fitting the deck logs"};
            case TEND_FIRE: return new String[]{
                "feeding sticks into the fire",
                "poking the embers back to life",
                "blowing gently on the coals",
                "banking the fire for the night",
                "adding wood a little at a time",
                "watching the flames catch and hold",
                "keeping the flames fed",
                "stacking wood by the fire",
                "shielding the fire from the wind",
                "raking the coals together"};
            case SLEEP: return new String[]{
                "on " + poss + " back",
                "on " + poss + " side, knees drawn up",
                "tucked up small",
                "sprawled out",
                "face-down in the sand",
                "breathing slow and even",
                "dead still",
                "twitching now and then",
                "with " + poss + " hands tucked under " + poss + " head",
                "breathing deep and slow",
                "still as driftwood",
                "with " + poss + " cheek on " + poss + " hands"};
            case EAT: return new String[]{
                "taking small bites",
                "eating with " + poss + " hands",
                "savouring every bite",
                "bolting it down",
                "eating in silence",
                "licking " + poss + " fingers clean",
                "scraping the bowl clean",
                "eating slow, making it last",
                "eating with relish",
                "picking at it, thinking"};
            case DRINK: return new String[]{
                "drinking in small sips",
                "drinking deep",
                "cupping the water in " + poss + " hands",
                "gulping it down",
                "drinking like it might run out",
                "wiping " + poss + " mouth after"};
            case REST: return new String[]{
                "with " + poss + " eyes closed",
                "stretched out",
                "leaning against a tree",
                "sitting very still",
                "watching the clouds",
                "dozing in the shade",
                "lying flat, staring at the sky",
                "resting " + poss + " feet",
                "resting in the quiet",
                "with " + poss + " arms behind " + poss + " head",
                "lying back, resting",
                "sitting in the shade, resting"};
            case SOCIALIZE: return new String[]{
                "talking quietly",
                "laughing now and then",
                "listening more than talking",
                "gesturing as " + subj + " talks",
                "leaning in close",
                "nodding along",
                "laughing under " + poss + " breath",
                "talking with " + poss + " hands",
                "trading news",
                "talking it over"};
            case COMFORT: return new String[]{
                "sitting close by",
                "saying very little",
                "just being there",
                "sharing the silence",
                "sitting shoulder to shoulder",
                "watching the fire together",
                "sitting close",
                "a hand on the shoulder"};
            case TEND_WOUND: return new String[]{
                "working carefully",
                "with steady hands",
                "cleaning it gently",
                "taking " + poss + " time over it",
                "working gently",
                "dabbing at it gently",
                "working slow and gentle",
                "checking the edges twice",
                "working with a steady hand",
                "cleaning it with care",
                "pressing the dressing down",
                "checking it over twice"};
            case CARE_FOR_BABY: return new String[]{
                "humming softly",
                "murmuring to the little one",
                "checking the baby over and over",
                "swaying gently",
                "rocking slow",
                "kissing the baby's forehead"};
            case WATCH_SEA: return new String[]{
                "shading " + poss + " eyes",
                "squinting into the glare",
                "standing very still",
                "scanning the horizon, slow",
                "standing on tiptoe for a better look",
                "arms folded, watching"};
            case SWIM: return new String[]{
                "splashing about",
                "ducking under",
                "floating on " + poss + " back",
                "scrubbing at " + poss + " arms",
                "floating face-up",
                "shivering a little in the cold water"};
            case EXPLORE: return new String[]{
                "pushing through the brush",
                "moving slowly, looking at everything",
                "following a faint trail",
                "stopping to listen every few steps",
                "marking the way with broken twigs",
                "ducking under low branches"};
            case CLIMB: return new String[]{
                "climbing carefully",
                "testing each hold",
                "moving slow, hand over hand",
                "reaching for the next hold",
                "pausing to catch " + poss + " breath"};
            case TEACH: return new String[]{
                "patiently, step by step",
                "going slow so it sticks",
                "showing every step twice",
                "demonstrating it twice",
                "watching closely while they try"};
            case LEAD: return new String[]{
                "keeping everyone moving",
                "talking it through as " + subj + " goes",
                "checking on each person in turn",
                "calling the next job",
                "keeping the pace steady"};
            case WITHDRAWN: return new String[]{
                "hugging " + poss + " knees",
                "drawing in the sand",
                "staring at the sea",
                "picking at the sand",
                "tracing circles in the sand",
                "watching the waves come in"};
            case IDLE: return new String[]{
                "with nothing to do for once",
                "waiting for the next job",
                "watching the others work",
                "kicking at the sand",
                "sitting with " + poss + " chin on " + poss + " knees",
                "watching the fire burn down",
                "sitting in the sun",
                "watching the sea",
                "doing nothing much",
                "taking a breather"};
            case ARGUE: return new String[]{
                "voice rising",
                "arms crossed",
                "standing " + poss + " ground",
                "jaw set",
                "not backing down"};
            case GIVE_BIRTH: return new String[]{
                "breathing through it",
                "gripping the sand",
                "holding on tight",
                "gripping whoever is nearest"};
            default: return new String[]{
                "working steadily",
                "at a good clip",
                "slow and careful",
                "taking " + poss + " time",
                "making good progress",
                "struggling a little",
                "at a steady rhythm",
                "working with " + poss + " sleeves rolled up",
                "humming while " + subj + " works",
                "pausing to wipe " + poss + " brow",
                "working in silence",
                "with " + poss + " mind on the job"};
        }
    }

    /**
     * One short reason clause, tied to real state (needs, weather,
     * stores, a wound, grief, a promise). Never null/empty for a living
     * person; "" only when the person is not alive.
     *
     * <p>v1.6.2 uniqueness: the returned clause goes through
     * {@link Phrasing#fixPronouns(String, Person)} — every "they" in
     * these clauses is this one person, so "they are hungry" for Daniel
     * reads "he is hungry". The two clauses whose pronoun belongs to
     * someone else (COMFORT's target) are written with that person's
     * pronoun directly and contain no bare "they".
     */
    public static String activityWhy(Sim sim, Person p) {
        if (p == null || !p.alive) return "";
        return Phrasing.fixPronouns(activityWhyRaw(sim, p), p);
    }

    private static String activityWhyRaw(Sim sim, Person p) {
        if (p == null || !p.alive) return "";
        if (sim == null) return "because someone has to do it";
        long now = sim.elapsedMinutes;
        Person target = targetPerson(sim, p);
        switch (p.activity) {
            case EAT:
                return p.body.hunger < 40
                        ? variant(sim, p, "they are hungry", "their stomach has been empty for hours", "they need food")
                        : variant(sim, p, "it is time to eat while there is food", "there is food, and it is time to eat");
            case DRINK:
                return variant(sim, p, "they are thirsty", "their throat is dry", "they need water");
            case SLEEP: {
                // v1.6.2 uniqueness (worker G2): the sentence itself now
                // carries the exact elapsed time, so the why no longer
                // repeats it.
                return p.body.sleep < 20
                        ? variant(sim, p, "they can barely keep their eyes open", "they are falling asleep where they stand", "their eyes will not stay open")
                        : variant(sim, p, "they are exhausted", "the day took everything out of them", "they need the sleep");
            }
            case REST:
                if (p.body.pain > 50) return variant(sim, p, "they are in too much pain to work", "the pain will not let them work");
                if (p.pregnant) return "the baby is due soon and she needs to rest";
                if (p.body.sleep < 30) return variant(sim, p, "they need to rest", "their body needs a break");
                return variant(sim, p, "they need to catch their breath", "they have been going all day");
            case WITHDRAWN:
                if (p.mind.grief > 40) return variant(sim, p, "they are grieving and need to be alone", "the grief needs room");
                if (p.mind.willToLive < 30) return variant(sim, p, "their will to keep going is running low", "they are barely holding on");
                return variant(sim, p, "they need time alone after everything that has happened", "they need a while alone with their thoughts");
            case COMFORT:
                if (target != null) return variant(sim, p,
                        target.firstName + " has gone quiet and needed someone to sit with " + Phrasing.obj(target),
                        target.firstName + " looked like " + Phrasing.subj(target) + " could use some company");
                return "someone nearby needed a friendly face";
            case SOCIALIZE:
                return variant(sim, p, "they needed to hear another voice for a while", "they wanted company", "talking helps pass the long day");
            case ARGUE:
                return variant(sim, p, "tempers have been short and something had to be said",
                        "something had to be said, like it or not");
            case CARE_FOR_BABY:
                return variant(sim, p, "the baby needs someone close", "the little one needs holding");
            case GIVE_BIRTH:
                return "the baby is coming";
            case FORAGE: case FISH: case HUNT: {
                double meals = sim.island.totalMeals(now);
                if (meals < 5) return variant(sim, p,
                        "there are only " + (int) meals + " meals left in store",
                        "the stores are nearly empty — only " + (int) meals + " meals left");
                if (p.body.hunger < 40) return variant(sim, p,
                        "they are hungry and the camp needs food",
                        "their stomach is empty and the camp needs food");
                return variant(sim, p, "the camp needs food", "there is never enough food in store");
            }
            case COLLECT_FIREWOOD: {
                double wood = sim.island.resource(Types.Resource.FIREWOOD);
                if (wood < 20) return variant(sim, p, "the firewood pile is almost gone", "there is barely any firewood left");
                if (sim.island.fireLit && sim.island.fireFuel < 40) return variant(sim, p, "the fire is burning low", "the fire needs wood before it goes out");
                return variant(sim, p, "the fire needs feeding", "the fire will not feed itself");
            }
            case MAKE_FIRE:
                return sim.island.fireLit
                        ? variant(sim, p, "the fire went out and someone has to start it again", "the fire died and has to be lit again")
                        : variant(sim, p, "there is no fire and the night is coming", "there is no fire yet and the dark is coming");
            case TEND_FIRE:
                return p.body.warmth < 30
                        ? variant(sim, p, "they are cold and the fire is the warmest place", "the cold is getting to them and the fire helps")
                        : variant(sim, p, "the fire needs keeping", "someone has to keep the fire going");
            case COLLECT_WATER:
                return sim.island.storedWaterLitres(now) < 3
                        ? variant(sim, p, "the stored water is almost gone", "there is almost no water left in store")
                        : variant(sim, p, "they are thirsty and the camp needs water", "the camp needs water and they are thirsty too");
            case BUILD_SHELTER:
                return sim.island.hasShelter()
                        ? variant(sim, p, "the shelter needs work", "the shelter is not finished yet", "the roof still needs work")
                        : variant(sim, p, "there is still no proper shelter", "nobody has a proper roof yet", "sleeping in the open is getting old");
            case COOK:
                return variant(sim, p, "there is raw fish and a lit fire — dinner will not cook itself",
                        "the fish will not cook itself", "someone has to cook, and the fire is lit");
            case EXPLORE:
                return variant(sim, p, "there are still parts of this island nobody has seen",
                        "someone has to find out what is past the trees", "the island still has places nobody has seen");
            case GATHER_HERBS:
                return sim.findMostInjured(p) != null
                        ? variant(sim, p, "someone is hurt and the camp needs medicine", "someone is hurt and the plants might help")
                        : variant(sim, p, "the camp needs healing plants", "the medicine plants are worth gathering");
            case MAKE_TOOL:
                return variant(sim, p, "the camp still needs tools", "a good tool saves hours of work", "there are never enough tools");
            case MAINTAIN:
                return variant(sim, p, "things break out here and someone has to fix them",
                        "the camp falls apart if nobody mends it", "something always needs fixing");
            case TEACH:
                return variant(sim, p, "someone needs to learn this before it is needed",
                        "the skill dies if it is not passed on");
            case LEAD:
                return variant(sim, p, "someone has to keep the camp together", "the camp needs someone holding it together");
            case BUILD_RAFT:
                return variant(sim, p,
                        Phrasing.subj(p) + " still believes the raft is the way home",
                        "the raft is the way home, " + Phrasing.subj(p) + " is sure of it");
            case WATCH_SEA:
                return variant(sim, p, "they are watching for a ship that might never come", "they keep watch over the horizon for a ship");
            case TEND_SIGNAL_FIRE:
                // v1.8.12 W8 (W5 leftover): the why names the fire, not
                // the smoke — the person tends a fire, and the smoke is
                // only what it makes.
                return variant(sim, p, "a ship might pass today and the signal fire has to be ready",
                        "the signal has to be ready if a ship passes");
            case MAKE_SOS:
                return variant(sim, p, "if a plane flies over, the letters in the sand have to be there",
                        "a plane could fly over any day and the letters have to be ready");
            case BUILD_COLLECTOR:
                return variant(sim, p, "rain is free water, if someone catches it",
                        "the next rain should not run off into the sand");
            case DIG_LATRINE:
                return variant(sim, p, "the camp needs a proper place for waste",
                        "waste has to go somewhere that is not the stream");
            case TEND_WOUND:
                if (target != null && target.id != p.id) return variant(sim, p,
                        target.firstName + " is hurt",
                        target.firstName + " is hurt and the wound needs cleaning");
                return "they have a wound that needs care";
            case TREAT_TOOTH:
                return variant(sim, p, "their tooth aches too much to ignore", "the tooth will not let them think about anything else");
            case MAKE_CLOTHES:
                return variant(sim, p, "they need clothes that hold together", "their clothes are falling apart");
            case DRY_FOOD:
                return variant(sim, p, "food keeps longer dried, and the lean days will come",
                        "dried food is food for later");
            case MAKE_SALT:
                return variant(sim, p, "salt keeps food — and people — going", "salt is worth its weight out here");
            case PLANT_TREE:
                return variant(sim, p, "a tree planted today feeds someone years from now",
                        "someone years from now will eat from this tree");
            // v2.0 Phase 2a: tending the Valley plots.
            case TEND_FARM:
                // No pronouns here: fixPronouns would read any "they"/"their"
                // as the tender's, but the crops are the subject.
                return variant(sim, p, "tending keeps the crops growing",
                        "a tended plot feeds the camp");
            case SWIM:
                return p.body.hygiene < 45
                        ? variant(sim, p, "they need to wash", "the dirt has been on them for days")
                        : variant(sim, p, "the stream is the only bath there is", "the cold water is the only wash there is");
            case CLIMB:
                return variant(sim, p, "the view — or the fruit — is up there", "something up there is worth the climb");
            case IDLE:
                break;
            default:
                break;
        }
        // IDLE (and anything unhandled): the body's own reasons first.
        if (p.body.hunger < 25) return variant(sim, p, "they are hungry", "their stomach is empty");
        if (p.body.thirst < 25) return variant(sim, p, "they are thirsty", "their throat is dry");
        if (p.body.sleep < 20) return variant(sim, p, "they are exhausted", "they can barely stay awake");
        if (p.body.pain > 60) return variant(sim, p, "they are in pain", "something hurts too much to work");
        if (p.mind.grief > 50) return variant(sim, p, "they are grieving", "the loss is heavy today");
        if (p.mind.willToLive < 30) return variant(sim, p, "they are holding on by a thread", "they are barely holding on");
        if (p.activity == Types.Activity.IDLE) return variant(sim, p, "they are catching their breath between jobs", "they are resting between jobs");
        return variant(sim, p, "because someone has to do it", "because the work does not stop");
    }

    /** Newest entry of the person's thought list, or null. */
    public static Thought latestThought(Person p) {
        if (p == null || p.mind == null || p.mind.thoughts.isEmpty()) return null;
        return p.mind.thoughts.get(p.mind.thoughts.size() - 1);
    }

    /**
     * The other person this person is with right now: the activity
     * target when it names a living person, else the living person they
     * are closest to at the same place. Null when alone. Never throws.
     */
    public static Person companionNow(Sim sim, Person p) {
        try {
            if (sim == null || p == null || !p.alive) return null;
            // v1.8.12 (W1, deep gap 3): nobody away from camp is company
            // for a chat — neither as the person nor as their companion.
            if (Escape.isAway(sim, p.id)) return null;
            Person target = targetPerson(sim, p);
            if (target != null && !Escape.isAway(sim, target.id)) return target;
            Person best = null;
            double bestAff = -1000;
            for (Person q : sim.people) {
                if (q == null || !q.alive || q.id == p.id) continue;
                if (Escape.isAway(sim, q.id)) continue;
                if (q.location != p.location) continue;
                if (q.ageYears == 0) continue; // a baby is not company for a chat
                double aff = p.affinityTo(q.id);
                if (best == null || aff > bestAff) { best = q; bestAff = aff; }
            }
            return best;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Newest-first exchanges involving that person, up to {@code max}. */
    public static List<Dialogue> recentDialogues(Sim sim, int personId, int max) {
        List<Dialogue> out = new ArrayList<>();
        if (sim == null || sim.dialogues == null || max <= 0) return out;
        for (int i = sim.dialogues.size() - 1; i >= 0 && out.size() < max; i--) {
            Dialogue d = sim.dialogues.get(i);
            if (d != null && (d.speakerId == personId || d.listenerId == personId)) out.add(d);
        }
        return out;
    }

    /**
     * Newest-first exchanges between this person and one partner only,
     * up to {@code max}. A dialogue has exactly two voices; filtering
     * by partner is what keeps a "Talking with X" header honest.
     */
    public static List<Dialogue> recentDialoguesWith(Sim sim, int personId, int partnerId, int max) {
        List<Dialogue> out = new ArrayList<>();
        if (sim == null || sim.dialogues == null || max <= 0) return out;
        for (int i = sim.dialogues.size() - 1; i >= 0 && out.size() < max; i--) {
            Dialogue d = sim.dialogues.get(i);
            if (d != null && ((d.speakerId == personId && d.listenerId == partnerId)
                    || (d.speakerId == partnerId && d.listenerId == personId))) out.add(d);
        }
        return out;
    }

    /**
     * v1.7 talking-with fix: the person this person's page should say
     * they are talking with. The newest dialogue involving them names
     * its own partner — that partner is who the exchange shown is
     * actually with. Only when they have no recent dialogue does the
     * header fall back to who they are with right now
     * ({@link #companionNow}). Before this fix the header named the
     * companion while the exchange shown was with someone else entirely
     * ("Talking with Rosa" over an exchange with Marcus).
     */
    public static Person talkingPartner(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive) return null;
        // v1.7.3 sleep coherence: skip exchanges hidden by the render
        // guard (recorded inside a sleep stint) — the header must name
        // the partner of the exchange actually shown, never a hidden one.
        List<Dialogue> recent = recentDialogues(sim, p.id, 5);
        for (Dialogue d : recent) {
            if (!isDialogueVisible(sim, d)) continue;
            int partnerId = d.speakerId == p.id ? d.listenerId : d.speakerId;
            Person partner = sim.getPerson(partnerId);
            if (partner != null && partner.alive) return partner;
        }
        return companionNow(sim, p);
    }

    // ------------------------------------------------------------ hourly tick

    /**
     * Hourly aliveness: called once per person per sim-hour from
     * {@link Sim#hourly()}. A small chance of a visible moment, and a
     * small chance of a few words with whoever they are with. Display
     * only — no stat effects, aliveRng only.
     */
    public static void tickHourly(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive || p.ageYears == 0) return;
        // v1.8.12 (W1, deep gap 3): Sim.hourlyPerson has no at-sea guard,
        // so this is the gate — a person at sea or missing has no camp
        // moments and no camp dialogue. The sea's own tick speaks for them.
        if (Escape.isAway(sim, p.id)) return;
        // v1.7.3 sleep coherence: a sleeping person produces NOTHING
        // except dreams — no moments, no dialogue. (Dream.maybeDream is
        // the only allowed sleep content, and it gates on SLEEP itself.)
        if (p.activity == Types.Activity.SLEEP) return;
        if (sim.aliveRng.chance(MOMENT_CHANCE_PER_HOUR)
                && !(Realism.campInNeed(sim) && sim.aliveRng.chance(0.75))) maybeMoment(sim, p);
        Person companion = companionNow(sim, p);
        if (companion != null && p.id < companion.id
                && sim.aliveRng.chance(DIALOGUE_CHANCE_PER_HOUR)) {
            // Alternate who speaks first by the hour, so the same person
            // is not always the one starting the conversation.
            boolean speakerFirst = ((sim.elapsedMinutes / 60) % 2 == 0);
            generateDialogue(sim, speakerFirst ? p : companion, speakerFirst ? companion : p);
        }
    }

    /**
     * Ambient dialogue between two people who are already talking
     * (SOCIALIZE / COMFORT resolution). No chance roll here — the
     * caller decides how often. Returns true when an exchange was
     * recorded. Applies only the small v1.8.12 affinity nudge (see
     * {@link #applyDialogueEffects}) — no will, trust or survival
     * effects.
     */
    public static boolean maybeDialogue(Sim sim, Person a, Person b) {
        if (sim == null || a == null || b == null) return false;
        // v1.8.12 (W1, deep gap 3): neither side of a conversation may be
        // away from camp — a partner who sailed mid-chat is gone.
        if (Escape.isAway(sim, a.id) || Escape.isAway(sim, b.id)) return false;
        // v1.7.3 sleep coherence: neither side of a conversation may be asleep.
        if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) return false;
        return generateDialogue(sim, a, b);
    }

    /**
     * A small visible moment for this person (called from an activity
     * start behind the caller's own chance roll). Returns true when a
     * moment was recorded. Display only — no stat effects.
     */
    public static boolean maybeMoment(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive || p.ageYears == 0) return false;
        // v1.7.3 sleep coherence: a sleeping person has no visible moments.
        if (p.activity == Types.Activity.SLEEP) return false;
        long now = sim.elapsedMinutes;
        // Cooldown: at most one moment per person per 3 hours.
        List<EventLog.Entry> entries = sim.log.entries();
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.minute < now - MOMENT_COOLDOWN_MINUTES) break;
            if (EventLog.MOMENT.equals(e.category) && e.personId == p.id) return false;
        }
        String text = null;
        for (int tries = 0; tries < 3 && text == null; tries++) {
            String candidate = pickMoment(sim, p);
            if (candidate == null) return false;
            if (!recentMomentText(sim, p, candidate, 360)) text = candidate;
        }
        if (text == null) return false;
        sim.log(now, EventLog.MOMENT, p.id, text);
        return true;
    }

    /** True when this person already had a moment with this text recently. */
    private static boolean recentMomentText(Sim sim, Person p, String text, long window) {
        long now = sim.elapsedMinutes;
        List<EventLog.Entry> entries = sim.log.entries();
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.minute < now - window) break;
            // v1.6.2 uniqueness: a stored entry may carry a detail tail
            // appended by the log guard, so match by prefix as well as
            // exactly — otherwise the tail defeats this cooldown.
            if (EventLog.MOMENT.equals(e.category) && e.personId == p.id
                    && (text.equals(e.text) || e.text.startsWith(text + " "))) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ dialogue gen

    /** Generate, store and log one exchange. False when a gate stops it. */
    private static boolean generateDialogue(Sim sim, Person a, Person b) {
        if (a == null || b == null || a.id == b.id) return false;
        if (!a.alive || !b.alive) return false;
        // v1.8.12 (W1, deep gap 3): the choke point — no exchange may be
        // generated with a speaker or listener who is at sea or missing,
        // whatever the caller.
        if (Escape.isAway(sim, a.id) || Escape.isAway(sim, b.id)) return false;
        // v1.7.3 sleep coherence: the choke point — no exchange may be
        // generated with a sleeping speaker or listener, whatever the caller.
        if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) return false;
        if (a.ageYears < 3 || b.ageYears < 3) return false; // the very small cannot hold up their end yet
        long now = sim.elapsedMinutes;
        String lastPairText = lastPairExchangeText(sim, a.id, b.id);
        if (lastPairText != null) {
            // The pair talked very recently — let the moment breathe.
            Dialogue last = lastPairDialogue(sim, a.id, b.id);
            if (last != null && now - last.minute < DIALOGUE_PAIR_COOLDOWN_MINUTES) return false;
        }
        String[] exchange = null;
        String joined = null;
        // v1.6.2 uniqueness (worker G): re-pick while the rendered
        // exchange (names included, normalised) was already used anywhere
        // in this save — the same words in different mouths are still the
        // same sentence. After 8 tries, skip the exchange entirely
        // (display-only, so skipping costs nothing); the log guard would
        // tail it as a last resort, but the stored Dialogue would keep
        // the untailed lines, so a skip is the honest guarantee.
        for (int tries = 0; tries < 8 && exchange == null; tries++) {
            String[] cand = pickExchange(sim, a, b);
            // v1.6.2 uniqueness: a null pick means every varied form
            // was exhausted — retry with a fresh draw, up to 8 tries.
            if (cand == null || cand.length < 2) continue;
            String candJoined = String.join(" / ", cand);
            if (lastPairText != null && lastPairText.equals(candJoined)) continue;
            StringBuilder probe = new StringBuilder();
            for (int i = 0; i < cand.length; i++) {
                if (i > 0) probe.append(' ');
                probe.append((i % 2 == 0 ? a.firstName : b.firstName)).append(": \"").append(cand[i]).append('"');
            }
            if (Phrasing.usedWithin(sim, probe.toString(), Talk.QUIET_MINUTES)) continue;
            exchange = cand;
            joined = candJoined;
        }
        if (exchange == null) return false;
        List<String> lines = new ArrayList<>();
        for (String line : exchange) lines.add(line);
        // v1.6.2 uniqueness: each spoken line is itself a sentence the
        // player reads (person page, quoted), so each line's normalised
        // form joins the used set — later picks skip it (Phrasing.pick)
        // and varyLine() varies it with an aside.
        for (String line : lines) Phrasing.markUsed(sim, line);
        // v2.0 voice pass: each line is said the way its speaker talks.
        for (int i = 0; i < lines.size(); i++) lines.set(i, Self.speak(i % 2 == 0 ? a : b, lines.get(i)));
        Dialogue d = new Dialogue(now, a.id, b.id, lines);
        sim.dialogues.add(d);
        while (sim.dialogues.size() > MAX_DIALOGUES) sim.dialogues.remove(0);
        // Rendered with alternating names so the log (and the UI) can
        // show who said what: A: "..." B: "..." A: "..."
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append((i % 2 == 0 ? a.firstName : b.firstName)).append(": \"").append(lines.get(i)).append('"');
        }
        sim.log(now, EventLog.DIALOGUE, a.id, sb.toString());
        // v1.8.12 W4 (audit-1 gap 11): dialogue changes something
        // between people — a little. Warmth (+0.5) and terseness
        // (−0.5) nudge mutual affinity; a warm exchange sometimes
        // plants a small kindness memory on both sides. Draws only on
        // aliveRng, never on sim.rng, so the world RNG order — and
        // survival balance — is untouched.
        applyDialogueEffects(sim, a, b, lastDialogueTopic);
        return true;
    }

    /** The small social effect of an exchange, by topic warmth. */
    static void applyDialogueEffects(Sim sim, Person a, Person b, String topic) {
        if (sim == null || a == null || b == null || topic == null) return;
        double nudge = 0;
        if ("warm".equals(topic) || "comfort".equals(topic)) nudge = 0.5;
        else if ("terse".equals(topic)) nudge = -0.5;
        if (nudge != 0) {
            a.changeAffinity(b.id, nudge);
            b.changeAffinity(a.id, nudge);
        }
        if (nudge > 0 && sim.aliveRng.chance(0.25)) {
            long now = sim.elapsedMinutes;
            a.mind.rememberEvent("A warm word from " + b.firstName + " when it was needed.",
                    Memory.KINDNESS_RECEIVED, 30, now, b.id);
            b.mind.rememberEvent("A warm word from " + a.firstName + " when it was needed.",
                    Memory.KINDNESS_RECEIVED, 30, now, a.id);
        }
    }

    /** Most recent exchange between this pair (either direction), or null. */
    private static Dialogue lastPairDialogue(Sim sim, int idA, int idB) {
        for (int i = sim.dialogues.size() - 1; i >= 0; i--) {
            Dialogue d = sim.dialogues.get(i);
            if (d == null) continue;
            if ((d.speakerId == idA && d.listenerId == idB)
                    || (d.speakerId == idB && d.listenerId == idA)) return d;
        }
        return null;
    }

    private static String lastPairExchangeText(Sim sim, int idA, int idB) {
        Dialogue d = lastPairDialogue(sim, idA, idB);
        return d == null ? null : d.joinedText();
    }

    /** Pick a 2–4 line exchange for this pair, in character. Lines are
     *  SPOKEN words (quoted when rendered), PG–R always, and avoid
     *  first-person pronouns — they are things said aloud, not inner
     *  thoughts. {A} / {B} are replaced with first names. */
    private static String[] pickExchange(Sim sim, Person a, Person b) {
        // v2.0 voice pass, step 2: talk that comes from what is true right
        // now (see Talk). The old random-topic generator below is only the
        // fallback for a moment with nothing pressing to talk about.
        if (a.ageYears >= 4 && b.ageYears >= 4 && sim.aliveRng.chance(0.85)) {
            String[] g = Talk.grounded(sim, a, b);
            if (g != null) { lastDialogueTopic = Talk.lastTopic; return g; }
        }
        // v2.0 first days: the old small-talk (shells, log counts) waits
        // until people have settled; early on they talk about what is
        // in front of them or say nothing.
        if (sim.dayNumber() < 7) return null;
        String topic = pickTopic(sim, a, b);
        // v1.8.12 W4 (audit-1 gap 9): a "people" exchange needs its
        // third person; without one (the event aged out between the
        // topic pick and here) it falls back to work talk.
        Person third = null;
        if ("people".equals(topic)) {
            third = findThirdPerson(sim, a, b);
            if (third == null) topic = "work";
        }
        lastDialogueTopic = topic;
        // About a third scripted (the hand-written exchanges, punchlines
        // intact), the rest composed from the topic's slot pools — the
        // scripted banks alone (~53 exchanges) cannot fill ~300
        // dialogues a month without repeating. All picks go through
        // Phrasing.pick (one aliveRng draw, scan for an unused variant).
        if (sim.aliveRng.chance(0.35)) {
            String[][] bank = bankFor(topic);
            if (bank != null && bank.length > 0) {
                String[] joinedBank = new String[bank.length];
                for (int i = 0; i < bank.length; i++) joinedBank[i] = String.join(" / ", bank[i]);
                String pickedJoined = Phrasing.pick(sim, joinedBank);
                for (int i = 0; i < bank.length; i++) {
                    if (joinedBank[i].equals(pickedJoined)) {
                        String[] exchange = bank[i];
                        String[] out = new String[exchange.length];
                        for (int j = 0; j < exchange.length; j++) {
                            out[j] = varyLine(sim, exchange[j].replace("{A}", a.firstName).replace("{B}", b.firstName));
                            if (out[j] == null) return null;
                        }
                        // v1.6.2 uniqueness: the picked joined form counts
                        // as used, so a later scripted pick skips this
                        // exchange instead of re-picking it freely.
                        Phrasing.markUsed(sim, pickedJoined);
                        // v1.8.12 W4 (audit-1 gap 8): a scripted line
                        // naming someone dead — or one of the speakers —
                        // is not spoken; the caller re-picks.
                        if (!exchangeNamesValid(sim, a, b, out)) return null;
                        return withHabitLine(sim, a, out);
                    }
                }
            }
        }
        String opener = Phrasing.pick(sim, openersFor(topic));
        // v1.7.3 dialogue coherence: a question gets an ANSWER, not a
        // random acknowledgement. The composed path used to pair any
        // opener with any reply from the topic's generic pool, so "Do
        // you think anyone lived here before?" could be answered with
        // "True enough." — Pedro's exact complaint. Now a question
        // opener takes its matched reply from the pair table below;
        // statement openers keep the generic reply pool (an
        // acknowledgement fits any statement). The joke topic is fully
        // paired — its reply pool lines only make sense after specific
        // openers, so no joke opener takes a random reply at all.
        String reply = opener == null ? null : matchedReplyFor(topic, opener);
        // v2.0 voice pass: a statement answered by a random stock phrase
        // ("That is one way to look at it.") is the old template feel. Only
        // matched question-and-answer pairs survive; otherwise say nothing.
        if (reply == null && !"kid".equals(topic)) return null;
        if (reply == null) reply = Phrasing.pick(sim, repliesFor(topic));
        if (opener == null || reply == null) return null;
        // v1.8.12 W4 (audit-1 gap 9): fill in the third person's name
        // BEFORE varyLine claims the line — the name is part of the
        // sentence the uniqueness check sees.
        if (third != null) {
            opener = opener.replace("{C}", third.firstName);
            reply = reply.replace("{C}", third.firstName);
        }
        String vOpener = varyLine(sim, opener);
        String vReply = varyLine(sim, reply);
        if (vOpener == null || vReply == null) return null;
        if (sim.aliveRng.chance(0.5)) {
            // v1.8.2 dialogue closers: a closer must follow the exchange,
            // not just the topic. The joke pairs carry a matched closer
            // (third element) — "I would eat there." after the restaurant
            // joke, never "The island laughs, anyway." Other topics fall
            // back to the topic pool, whose non-sequiturs are gone.
            String closer = matchedCloserFor(topic, opener);
            if (closer == null) closer = Phrasing.pick(sim, closersFor(topic));
            if (closer == null) {
                String[] two = {vOpener, vReply};
                if (!exchangeNamesValid(sim, a, b, two)) return null;
                return withHabitLine(sim, a, two);
            }
            if (third != null) closer = closer.replace("{C}", third.firstName);
            String vCloser = varyLine(sim, closer);
            if (vCloser == null) {
                String[] two = {vOpener, vReply};
                if (!exchangeNamesValid(sim, a, b, two)) return null;
                return withHabitLine(sim, a, two);
            }
            String[] three = {vOpener, vReply, vCloser};
            if (!exchangeNamesValid(sim, a, b, three)) return null;
            return withHabitLine(sim, a, three);
        }
        String[] two = {vOpener, vReply};
        if (!exchangeNamesValid(sim, a, b, two)) return null;
        return withHabitLine(sim, a, two);
    }

    /**
     * v1.8.12 W4 (audit-1 gap 11): the topic of the last exchange
     * pickExchange built, so generateDialogue can nudge affinity by
     * topic warmth. Set on every pickExchange call, read once by the
     * dialogue-resolution path that follows it.
     */
    private static String lastDialogueTopic = "work";

    /**
     * v1.8.12 W4 (audit-1 gap 8): a name-bearing line is only spoken
     * when the named person is alive and is neither speaker. Cast ids
     * are the buildCast order (Frank 0, Maya 1, Hannah 2, Kevin 3,
     * Rosa 4, Daniel 5, Grace 6, Tyler 7, Marcus 8, Sophie 9). The
     * "knees" joke is Frank's — it needs Frank alive and in the pair.
     */
    static boolean exchangeNamesValid(Sim sim, Person a, Person b, String[] lines) {
        if (lines == null) return false;
        for (String line : lines) {
            if (line == null) continue;
            if (line.contains("Hannah") && !nameUsable(sim, a, b, 2)) return false;
            if (line.contains("Grace") && !nameUsable(sim, a, b, 6)) return false;
            if (line.contains("Daniel") && !nameUsable(sim, a, b, 5)) return false;
            if (line.contains("Maya") && !nameUsable(sim, a, b, 1)) return false;
            if (line.contains("Frank") && !nameUsable(sim, a, b, 0)) return false;
            if (line.contains("knees")) {
                Person frank = sim == null ? null : sim.getPerson(0);
                if (frank == null || !frank.alive) return false;
                if (a.id != 0 && b.id != 0) return false;
            }
        }
        return true;
    }

    /** The named person (by cast id) is alive and is neither speaker. */
    private static boolean nameUsable(Sim sim, Person a, Person b, int id) {
        if (a.id == id || b.id == id) return false;
        Person named = sim == null ? null : sim.getPerson(id);
        return named != null && named.alive;
    }

    /**
     * v1.8.12 W4 (audit-1 gap 12): let a personality habit leak into
     * a dialogue — the speaker's own repeated behaviour as one extra
     * spoken line (at most 4 lines total, so the exchange stays short).
     * Draws only on aliveRng; a line that cannot be varied is dropped
     * rather than repeated.
     */
    private static String[] withHabitLine(Sim sim, Person speaker, String[] exchange) {
        if (true) return exchange; // v2.0 voice pass: a stray habit line after an exchange read as a non sequitur
        String habit = habitDialogueLine(speaker);
        if (habit == null) return exchange;
        if (!sim.aliveRng.chance(0.15)) return exchange;
        String varied = varyLine(sim, habit);
        if (varied == null) return exchange;
        String[] out = new String[exchange.length + 1];
        System.arraycopy(exchange, 0, out, 0, exchange.length);
        out[exchange.length] = varied;
        return out;
    }

    /** One spoken habit line for the speaker, or null. */
    static String habitDialogueLine(Person p) {
        if (p == null || p.mind == null || p.mind.personality == null) return null;
        for (String habit : p.mind.personality.habits) {
            if (habit == null) continue;
            String h = habit.toLowerCase(java.util.Locale.US);
            if (h.contains("counts things")) return "Sorry — I was counting the logs again. Old habit.";
            if (h.contains("mental ledger")) return "I keep a tally in my head. It is not about the debt, it is about knowing where we stand.";
            if (h.contains("hums when")) return "Sorry, I was humming again. I do that when I am nervous.";
            if (h.contains("dead phone")) return "I reached for my phone again. It is not there. It is never there.";
            if (h.contains("talks to her belly")) return "The baby kicked just now. Sorry — I was listening to that, not you.";
            if (h.contains("organises whatever")) return "I put the firewood in size order without thinking. Someone has to.";
            if (h.contains("plans routes")) return "I already worked out the quickest way back. Old habit.";
            if (h.contains("reaches for a cigarette")) return "My hand reached for a cigarette again. There is not one. There never is.";
            if (h.contains("braids grass")) return "I was braiding grass while you talked. It helps me listen, somehow.";
            if (h.contains("takes things apart")) return "I was taking it apart in my head. It helps me think.";
            if (h.contains("talks through problems")) return "Saying it out loud helps. I hear the answer halfway through.";
            if (h.contains("names plants")) return "That one is plantain. I say the names out loud so I remember them.";
            if (h.contains("shelves things")) return "I lined the stores up straight. It feels more like a place, that way.";
            if (h.contains("taps his foot") || h.contains("paces while")) return "Sorry, I was pacing. I think better on my feet.";
            if (h.contains("cracks his knuckles")) return "Sorry. Knuckles. I crack them before I lift anything.";
            if (h.contains("frames scenes")) return "I framed that in my hands just now. It would have been a good photograph.";
            if (h.contains("notices what everyone else")) return "Did you see that shell? Nobody else walks past the way I do.";
        }
        return null;
    }

    /**
     * v1.7.3 dialogue coherence: the matched reply for an opener, or
     * null when the opener takes the generic reply pool. Every opener
     * ending in "?" in openersFor() is covered here (work 3, food 4,
     * home 4, island 2, joke 3, kid 9), plus every joke statement
     * opener — the joke reply pool lines only make sense after their
     * own opener. A question the table does not know is a bug:
     * ProbeSleepCoherence asserts the coverage by checking that no
     * question opener is ever answered with a generic acknowledgement.
     */
    private static String matchedReplyFor(String topic, String opener) {
        String[][] pairs = questionPairsFor(topic);
        if (pairs == null) return null;
        for (String[] pair : pairs) {
            if (pair != null && pair.length >= 2 && pair[0].equals(opener)) return pair[1];
        }
        return null;
    }

    /**
     * v1.8.2 dialogue closers: the matched closer for an opener, or
     * null when the pair carries none (third element of the pair table
     * — only the joke pairs have one so far). A null falls back to the
     * topic's closer pool. Package-private so ProbeV182FactsPronouns
     * can assert the pairing directly.
     */
    static String matchedCloserFor(String topic, String opener) {
        String[][] pairs = questionPairsFor(topic);
        if (pairs == null) return null;
        for (String[] pair : pairs) {
            if (pair != null && pair.length >= 3 && pair[0].equals(opener)) return pair[2];
        }
        return null;
    }

    private static String[][] questionPairsFor(String topic) {
        switch (topic) {
            case "work": return new String[][]{
                {"Is the fire hot enough for the pot yet?", "Almost. Another handful of wood and it will be."},
                {"How many logs is that now?", "Lost count after twenty. The pile speaks for itself."},
                {"Whose turn is it to watch the fire tonight?", "Yours, I think."}};
            case "food": return new String[][]{
                {"Is there any fruit left?", "A little. Save some for Hannah — she needs it most."},
                {"That smells good. What is in the pot?", "Fish, and whatever Grace said was safe to add."},
                {"Hungry again already?", "Always hungry. The work does that."},
                {"Do you miss real food? Like, from a shop?", "Every single day. A cold drink, most of all."}};
            case "home": return new String[][]{
                {"Do you think anyone back home knows about this yet?", "They must. Somebody must have noticed by now."},
                {"What is the first thing you will do, when this is over?", "Hug the kids. Then sleep in a real bed for a week."},
                {"Do you miss the noise? The traffic, the television, all of it?", "The noise, no. The people, yes. Every day."},
                {"Do you think the postman still comes to my street?", "Probably. The post never really stops, does it?"}};
            case "island": return new String[][]{
                {"Do you think anyone lived here before?", "Somebody built that stone pile by the cove. Or the sea did."},
                {"The tide was higher last night. Did you notice?", "I did. It nearly reached the firewood."}};
            case "joke": return new String[][]{
                {"What do you call a fish with no eyes?", "A fsh.", "Terrible. Tell it again tomorrow."},
                {"If the rescue ship comes tomorrow, what will you miss most?", "The cooking, obviously. Five-star fish, every night.", "Save me a table on the ship, then."},
                {"Race you to the stream?", "You always win. The knees, remember?", "Rematch tomorrow. Same knees."},
                {"You know what this island needs? A coffee shop.", "With a view of the sea and no customers at all.", "I would drink there."},
                {"Another day, another fish. Living the dream.", "The dream. Definitely the dream.", "Same dream, different day."},
                {"I have decided the crabs are in charge now.", "The crabs? They have my vote.", "Long live the crabs, then."},
                {"I have started naming the crabs. That one is the boss.", "Long live the boss, then.", "The boss approves."},
                {"If I see one more fish, I will start a restaurant.", "Save me a table by the sea.", "I would eat there."},
                {"Island rule: whoever cooks does not wash up.", "Agreed. New rule, effective immediately.", "Then I am cooking for the rest of my life."}};
            case "kid": return new String[][]{
                {"Why is the sea so loud at night?", "The waves are bigger after dark. The moon pulls them in."},
                {"Can fish see people?", "They can see shadows. Stay still and they come closer."},
                {"When do the boats come back?", "Soon, little one. The grown-ups are working on it."},
                {"What is that bird doing?", "Looking for breakfast, same as everyone."},
                {"Why does the fire crackle like that?", "The wood is talking. Dry wood pops, wet wood hisses."},
                {"Can a crab bite?", "It can pinch. Best to watch with eyes, not fingers."},
                {"Where does the sea go when the tide is out?", "It pulls back to make room, then it comes home again."},
                {"Do crabs sleep?", "They rest under the rocks when the tide goes out."},
                {"Why do the stars not fall down?", "They are too far away to fall. They just hang there, watching."}};
            // v1.8.12 W4 (audit-1 gap 9): matched replies for the
            // "people" questions — a question about a third person gets
            // an answer about that person, never a generic nod.
            case "people": return new String[][]{
                {"Did you hear what happened to {C}?", "I did. I have been thinking about it all day."},
                {"Have you talked to {C} since it happened?", "Not yet. I did not know what to say."},
                {"What do you think {C} will do now?", "Whatever {C} needs to do. We will be here either way."}};
            default: return null;
        }
    }

    private static String pickTopic(Sim sim, Person a, Person b) {
        boolean eitherChild = (a.ageYears >= 1 && a.ageYears < 13) || (b.ageYears >= 1 && b.ageYears < 13);
        if (eitherChild && sim.aliveRng.chance(0.6)) return "kid";
        double mutual = Math.min(a.affinityTo(b.id), b.affinityTo(a.id));
        if (mutual <= -10) return sim.aliveRng.chance(0.5) ? "terse" : "work";
        // v1.8.12 W4 (audit-1 gap 9): two people who lived through a
        // death, a birth or a broken shin together talk about the
        // third person it happened to — gated on affinity, so strangers
        // do not gossip and enemies do not confide.
        if (mutual >= 10 && findThirdPerson(sim, a, b) != null && sim.aliveRng.chance(0.5)) {
            return "people";
        }
        if (mutual >= 30 && sim.aliveRng.chance(0.5)) return sim.aliveRng.chance(0.5) ? "warm" : "joke";
        boolean sameWork = a.activity == b.activity && isWorkActivity(a.activity);
        if (sameWork && sim.aliveRng.chance(0.6)) return "work";
        if ((a.body.hunger < 40 || b.body.hunger < 40) && sim.aliveRng.chance(0.5)) return "food";
        if (a.activity == Types.Activity.COMFORT || b.activity == Types.Activity.COMFORT) return "comfort";
        if (sim.isNight() && sim.aliveRng.chance(0.5)) return "home";
        double roll = sim.aliveRng.nextDouble();
        if (roll < 0.25) return "work";
        if (roll < 0.45) return "food";
        if (roll < 0.65) return "island";
        if (roll < 0.80) return "home";
        if (roll < 0.90) return "joke";
        return "warm";
    }

    /**
     * v1.8.12 W4 (audit-1 gap 9): the most recent third person — someone
     * other than the two speakers — named by a notable log event in the
     * last day (a death, a birth, a departure, a serious health event,
     * a discovery or a milestone). Deterministic scan, no RNG: the
     * chance roll lives in {@link #pickTopic}. A dead third person
     * still counts — people talk about the dead, too.
     */
    static Person findThirdPerson(Sim sim, Person a, Person b) {
        if (sim == null || sim.log == null) return null;
        long now = sim.elapsedMinutes;
        java.util.List<EventLog.Entry> entries = sim.log.entries();
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.minute < now - Sim.DAY_MINUTES) break;
            if (e.personId < 0 || e.personId == a.id || e.personId == b.id) continue;
            switch (e.category) {
                case EventLog.DEATH: case EventLog.BIRTH: case EventLog.DEPARTURE:
                case EventLog.HEALTH: case EventLog.DISCOVERY: case EventLog.MILESTONE:
                    Person third = sim.getPerson(e.personId);
                    if (third != null) return third;
                    break;
                default: break;
            }
        }
        return null;
    }

    private static boolean isWorkActivity(Types.Activity a) {
        switch (a) {
            case FORAGE: case FISH: case COLLECT_WATER: case COLLECT_FIREWOOD:
            case MAKE_FIRE: case TEND_FIRE: case BUILD_SHELTER: case COOK:
            case HUNT: case GATHER_HERBS: case MAKE_TOOL: case MAINTAIN:
            case BUILD_RAFT: case BUILD_COLLECTOR: case DIG_LATRINE:
            case DRY_FOOD: case MAKE_SALT: case PLANT_TREE: case MAKE_SOS:
            case TEND_FARM: // v2.0 Phase 2a
                return true;
            default:
                return false;
        }
    }

    // v1.6.2 uniqueness (worker G): composed exchanges. The scripted
    // banks above hold only ~53 exchanges for ~300 dialogues a month, so
    // re-picking fixed exchanges starves (and repeats) — instead most
    // exchanges are composed: an opener + a reply (+ sometimes a closer)
    // drawn per topic from the slot pools below. Replies are written as
    // open acknowledgements, so any reply fits any opener in its topic.
    // Every composed line then passes through varyLine(): a line whose
    // normalised form was already spoken gets a short spoken aside
    // appended ("Anyway.", "For now, anyway.", ...), so the line itself
    // stays new even when its base was used before.
    private static String[] openersFor(String topic) {
        switch (topic) {
            case "work": return new String[]{
                "That pile is getting taller.",
                "Mind the thorns on that one.",
                "Is the fire hot enough for the pot yet?",
                "This rope keeps slipping.",
                "The shelter held through the rain last night.",
                "How many logs is that now?",
                "The wood is green. It will smoke more than burn.",
                "We need more rope before the shelter goes up.",
                "Whose turn is it to watch the fire tonight?"};
            case "food": return new String[]{
                "Is there any fruit left?",
                "That smells good. What is in the pot?",
                "Hungry again already?",
                "Do you miss real food? Like, from a shop?",
                "The fish tastes better tonight.",
                "Save the bones for the broth.",
                "The pot could use something green in it.",
                "I dreamt about bread last night. Real bread.",
                "Save the fish heads. The broth needs them."};
            case "home": return new String[]{
                "Do you think anyone back home knows about this yet?",
                "What is the first thing you will do, when this is over?",
                "Back home, dinner is probably on the table right now.",
                "Mum used to sing while she cooked.",
                "Do you miss the noise? The traffic, the television, all of it?",
                "One day this will be a story to tell at dinner.",
                "Do you think the postman still comes to my street?",
                "I keep reaching for my phone. It is not there.",
                "Back home, the kettle would be on by now."};
            case "island": return new String[]{
                "Listen. No planes, no cars. Just the sea.",
                "That bird comes back every morning at the same time.",
                "Do you think anyone lived here before?",
                "The sky looks angry tonight.",
                "The stars are brighter here than anywhere back home.",
                "Found a shell shaped like a heart today.",
                "The tide was higher last night. Did you notice?",
                "There is a bird that copies the wind. Listen.",
                "This beach has more shells than I have seen in my life."};
            case "warm": return new String[]{
                "You look tired. Sit. The wood can wait ten minutes.",
                "You did well today. Really.",
                "Remember the first day? Not even a spark from the fire.",
                "Thanks. For sitting here yesterday.",
                "You have got a good eye for the ripe ones.",
                "You carried more than your share today.",
                "You have been quiet. That is all right. I am here.",
                "Whatever happens next, we have made it this far.",
                "You laugh the same way my sister does."};
            case "terse": return new String[]{
                "Move your feet. The basket goes here.",
                "That spot by the fire is taken.",
                "You took the last of the water.",
                "Do it properly or do not do it at all.",
                "That is my share. Leave it.",
                "Stop hovering. I am working.",
                "Not my problem. Fix it yourself.",
                "I said what I said.",
                "Stay out of my way and we will be fine."};
            case "joke": return new String[]{
                "What do you call a fish with no eyes?",
                "If the rescue ship comes tomorrow, what will you miss most?",
                "You know what this island needs? A coffee shop.",
                "Race you to the stream?",
                "Another day, another fish. Living the dream.",
                "I have decided the crabs are in charge now.",
                "I have started naming the crabs. That one is the boss.",
                "If I see one more fish, I will start a restaurant.",
                "Island rule: whoever cooks does not wash up."};
            case "kid": return new String[]{
                "Why is the sea so loud at night?",
                "Can fish see people?",
                "When do the boats come back?",
                "What is that bird doing?",
                "Why does the fire crackle like that?",
                "Can a crab bite?",
                "Where does the sea go when the tide is out?",
                "Do crabs sleep?",
                "Why do the stars not fall down?"};
            case "comfort": return new String[]{
                "It helps, talking like this.",
                "You do not have to carry it alone, you know.",
                "Breathe. The fire is lit, the food is cooking.",
                "Stay a while. No need to rush off.",
                "You slept better last night. I could tell.",
                "It is all right to be scared. Everyone is.",
                "You do not have to be brave all the time.",
                "I will stay up with you. The night is long anyway.",
                "Whatever you are carrying, it is heavy. Put it down a while."};
            // v1.8.12 W4 (audit-1 gap 9): talking about a third person.
            // {C} is the third person's first name, filled in by
            // pickExchange from findThirdPerson — never a speaker.
            case "people": return new String[]{
                "Did you hear what happened to {C}?",
                "{C} looked tired today. Did you notice?",
                "I keep thinking about {C}. That was a lot, what happened.",
                "{C} did well today. Someone should say it to {C}.",
                "Have you talked to {C} since it happened?",
                "I worry about {C}. {C} has gone quiet.",
                "{C} was different today. Quieter, somehow.",
                "What do you think {C} will do now?"};
            default: return openersFor("work");
        }
    }

    private static String[] repliesFor(String topic) {
        switch (topic) {
            case "terse": return new String[]{
                "Fine. It is there now.",
                "The fire is big enough for two.",
                "There is more at the stream.",
                "It is done. Check for yourself.",
                "Take it, then. I am done arguing.",
                "Working. Right. I will leave you to it."};
            case "kid": return new String[]{
                "The waves are bigger after dark. The moon pulls them in.",
                "They can see shadows. Stay still and they come closer.",
                "Soon, little one. The grown-ups are working on it.",
                "Looking for breakfast, same as everyone.",
                "The wood is talking. Dry wood pops, wet wood hisses.",
                "It can pinch. Best to watch with eyes, not fingers."};
            case "joke": return new String[]{
                "Do not —",
                "The cooking, obviously. Five-star fish, every night.",
                "With a view of the sea and no customers at all.",
                "You always win. The knees, remember?",
                "The dream. Definitely the dream.",
                "The crabs? They have my vote."};
            // v1.8.12 W4 (audit-1 gap 9): replies about a third person.
            case "people": return new String[]{
                "I saw it too. I have been thinking about it all day.",
                "I noticed. I did not know what to say, so I said nothing.",
                "Someone should sit with {C} for a while. Not me — I am no good at it.",
                "It will take {C} a while to come back from that.",
                "I keep wondering the same thing.",
                "We should check on {C} later, when the work is done."};
            default: return new String[]{
                "Right. I was thinking the same thing.",
                "Mmm. Could be.",
                "True enough.",
                "Let us see how it goes.",
                "Fair enough. You are probably right.",
                "I hope so. We will find out soon enough.",
                "Sounds about right to me.",
                "I would not bet against it.",
                "That is one way to look at it.",
                "Fair point. I had not thought of it that way."};
        }
    }

    private static String[] closersFor(String topic) {
        switch (topic) {
            case "work": return new String[]{
                "One job at a time.",
                "The work never ends, but neither do we.",
                "Good. Then back to it.",
                "Slow work is still work.",
                "One log, one branch, one day.",
                "The fire is lit. That is enough for today."};
            case "food": return new String[]{
                "Nothing goes to waste out here.",
                "Eat while there is food to eat.",
                "Tomorrow we do it all over again.",
                "Hunger makes a good cook of anyone.",
                "Salt makes everything taste like a meal.",
                "We eat well for people with no shop."};
            case "home": return new String[]{
                "And a good ending. The ending is the important part.",
                "We carry home with us. That is the whole trick.",
                "One day. Not yet, but one day.",
                "Home feels further every week, and closer too.",
                "One day we will tell this story at a real table.",
                "Home is waiting. It can wait a little longer."};
            case "island": return new String[]{
                "The quiet grows on you. Slowly.",
                "Small gifts, big days.",
                "The island gives, and the island takes.",
                "Makes the island feel smaller, somehow. And bigger, too.",
                "The island is strange. But it is ours now.",
                "Small island. Big sky."};
            case "warm": return new String[]{
                "Still. Thanks.",
                "We look after each other. That is the whole job.",
                "That is what we do here.",
                "Always. That will not change.",
                "That is how it goes here.",
                "One more day, then. Together."};
            case "terse": return new String[]{"Good.", "Hmm.", "Done.", "As you say.", "Fine.", "Move on, then."};
            case "joke": return new String[]{
                "Terrible. Tell it again tomorrow.",
                "Same joke, different day.",
                "You will be telling that one for years.",
                "Save that one for the rescue ship.",
                "Still funny. Somehow."};
            case "kid": return new String[]{
                "Good question. Keep asking them.",
                "The island is full of questions like that.",
                "Ask again tomorrow. The answer might change.",
                "That is a good one to wonder about.",
                "Keep your eyes open. You will see it yourself.",
                "The sea knows. It just does not tell."};
            case "comfort": return new String[]{
                "Then talk more. The night is long.",
                "Some days. Not today, though.",
                "Tomorrow, and the day after.",
                "The work always waits. People should not have to.",
                "Rest now. I am right here.",
                "Tomorrow will be kinder. I think so, anyway."};
            // v1.8.12 W4 (audit-1 gap 9): closers about a third person.
            case "people": return new String[]{
                "We should check on {C} later.",
                "That is what we do here. We look after each other.",
                "It will be all right. Not today, but one day.",
                "Someone should tell {C} that. Today, maybe.",
                "We keep going. For {C}, too."};
            default: return new String[]{"Right.", "We will see.", "Fair enough.", "One day at a time.", "That is that.", "On we go."};
        }
    }

    /** Short spoken asides for varyLine(): a line that was already spoken
     *  gets one appended, so the spoken line stays new. Standalone short
     *  sentences, in-voice, fitting after any line in an exchange. */
    private static final String[] ASIDES = {
        "Anyway.", "For now, anyway.", "Just saying.", "You know how it is.",
        "Same as always.", "It is what it is.", "That is the way of it.",
        "Or so I tell myself.", "Most days, anyway.", "So far, so good.",
        "That is all I know.", "Believe it or not.", "More or less.",
        "As far as I can tell.", "That much is true.", "No complaints, really.",
        "It could be worse.", "It could be better, too.", "We will see.",
        "Time will tell."};

    /**
     * A spoken line that stays new: if its normalised form was already
     * used in this save, append a short spoken aside (drawn on aliveRng,
     * scanning for a form not yet used). Singles first, then ordered
     * pairs of asides (20 + 380 forms per base line — the hottest reply
     * is spoken ~50x in 30 days, so pairs are far past the need).
     * Returns the line unchanged when it is fresh, and null when every
     * form is exhausted — the caller then skips the exchange rather
     * than repeating a line. A bare repeat is never returned. Draws
     * only on aliveRng.
     */
    private static String varyLine(Sim sim, String line) {
        if (line == null) return null;
        // v1.8.12 W2 (deep gap 8): the two week-language lines — "the
        // best catch all week" (WORK bank) and "Home feels further every
        // week" (home closer) — may only be spoken once a week has
        // actually passed. Before day 7 they are rewritten to true
        // equivalents, not suppressed, so dialogue volume is untouched.
        // Every spoken line in the sim flows through here, so this one
        // gate covers both sites.
        if (sim.elapsedMinutes < 7L * 1440) {
            if (line.contains("best catch all week")) {
                line = line.replace("best catch all week", "best catch yet");
            } else if (line.contains("further every week")) {
                line = line.replace("further every week", "further every day");
            }
        }
        // v2.0 voice pass: no tacked-on asides. Fresh this month -> say it;
        // otherwise the exchange is skipped (callers handle null).
        if (!Phrasing.usedWithin(sim, line, 4 * Phrasing.AMBIENT_QUIET_MINUTES)) return line; // stock lines and jokes rest four months
        if (true) return null;
        int start = sim.aliveRng.nextInt(ASIDES.length);
        for (int i = 0; i < ASIDES.length; i++) {
            String cand = line + " " + ASIDES[(start + i) % ASIDES.length];
            if (!Phrasing.alreadyUsed(sim, cand)) return cand;
        }
        for (int i = 0; i < ASIDES.length; i++) {
            for (int j = 0; j < ASIDES.length; j++) {
                if (i == j) continue;
                String cand = line + " " + ASIDES[(start + i) % ASIDES.length]
                        + " " + ASIDES[(start + j) % ASIDES.length];
                if (!Phrasing.alreadyUsed(sim, cand)) return cand;
            }
        }
        return null;
    }

    private static String[][] bankFor(String topic) {
        switch (topic) {
            case "work": return WORK;
            case "food": return FOOD;
            case "home": return HOME;
            case "island": return ISLAND;
            case "warm": return WARM;
            case "terse": return TERSE;
            case "joke": return JOKE;
            case "kid": return KID;
            case "comfort": return COMFORT;
            // v1.8.12 W4: "people" exchanges are always composed from
            // the slot pools (the third person's name is filled in per
            // exchange), never taken from a fixed bank.
            case "people": return null;
            default: return WORK;
        }
    }

    // Dialogue banks. Each exchange: 2–4 short spoken lines, alternating
    // speakers, first line is the speaker's. No first-person pronouns:
    // these are words said aloud, not inner thoughts. PG–R always.
    private static final String[][] WORK = {
        {"That pile is getting taller. Good work.", "The wood is still damp on this side. Give it a day by the fire.", "Damp wood, dry wood — it all burns in the end.", "Only if the fire stays lit."},
        {"Mind the thorns on that one.", "Got it. Thanks — nearly had a hand on them.", "Thorns, blisters, sunburn. The jungle charges for everything."},
        {"Two fish! That is the best catch all week.", "Beginner's luck, probably. Still counts.", "Luck counts double out here."},
        {"Is the fire hot enough for the pot yet?", "Almost. Another handful of wood and it will be.", "Then dinner is not far off."},
        {"This rope keeps slipping.", "Try the knot Daniel showed you. The one that looks wrong.", "The wrong-looking one? That held all night."},
        {"Pass the basket when it is full.", "Nearly there. Three more handfuls, maybe.", "Take your time. The fruit is not going anywhere."},
        {"The shelter held through the rain last night.", "Barely. One more storm like that and the roof goes.", "Then the roof gets fixed tomorrow. First job."},
        {"How many logs is that now?", "Lost count after twenty. The pile speaks for itself.", "Twenty logs and still going. Not bad for one morning."},
    };
    private static final String[][] FOOD = {
        {"Is there any fruit left?", "A little. Save some for Hannah — she needs it most.", "Already set aside. In the basket, under the leaves."},
        {"That smells good. What is in the pot?", "Fish, and whatever Grace said was safe to add.", "Grace said it was safe. That is good enough."},
        {"Hungry again already?", "Always hungry. The work does that.", "Eat, then. There is enough for one more bowl."},
        {"Do you miss real food? Like, from a shop?", "Every single day. A cold drink, most of all.", "A cold drink and a chair that does not wobble."},
        {"The fish tastes better tonight.", "The fire was hotter. Hot fire, better fish.", "Then keep the fire hot. That is the whole recipe."},
        {"Save the bones for the broth.", "Already saved. Nothing goes to waste out here.", "Nothing at all. Not even the bones."},
    };
    private static final String[][] HOME = {
        {"Do you think anyone back home knows about this yet?", "They must. Somebody must have noticed by now.", "Somebody noticed. Somebody always does."},
        {"What is the first thing you will do, when this is over?", "Hug the kids. Then sleep in a real bed for a week.", "A real bed. And a shower with hot water."},
        {"Back home, dinner is probably on the table right now.", "Do not think about that. It only makes the fish taste worse.", "Too late. Already thinking about it."},
        {"Mum used to sing while she cooked. This fire smells like that kitchen.", "Sing it, then. Nobody here will mind.", "Maybe later. When the fish is done."},
        {"Do you miss the noise? The traffic, the television, all of it?", "The noise, no. The people, yes. Every day.", "The people most of all."},
        {"One day this will be a story to tell at dinner.", "A long story. With a very long middle.", "And a good ending. The ending is the important part."},
    };
    private static final String[][] ISLAND = {
        {"Listen. No planes, no cars. Just the sea.", "Quiet, is it not? It took weeks to stop waiting for a noise.", "The quiet grows on you. Slowly."},
        {"That bird comes back every morning at the same time.", "Same branch, same song. It has a routine, same as everyone here.", "Maybe it thinks this camp is its routine now."},
        {"Do you think anyone lived here before?", "Somebody built that stone pile by the cove. Or the sea did.", "The sea builds strange things."},
        {"The sky looks angry tonight.", "Storm coming, probably. Best get the wood under cover.", "On it. You check the shelter ties."},
        {"The stars are brighter here than anywhere back home.", "No city lights to wash them out. Just the camp and the sky.", "Makes the island feel smaller, somehow. And bigger, too."},
        {"Found a shell shaped like a heart today.", "Keep it. The island gives small gifts sometimes.", "Small gifts, big days."},
    };
    private static final String[][] WARM = {
        {"You look tired. Sit. The wood can wait ten minutes.", "Ten minutes, then. You sound like a mother hen.", "Somebody has to say it."},
        {"You did well today. Really.", "You say that every day.", "Every day, it is true."},
        {"Remember the first day? Not even a spark from the fire.", "And now look. Fire, shelter, fish for dinner.", "Learned fast. Had to."},
        {"Thanks. For sitting here yesterday.", "Any time. That is what friends are for.", "Still. Thanks."},
        {"You have got a good eye for the ripe ones.", "Learned from watching you, mostly.", "Then the student is doing just fine."},
    };
    private static final String[][] TERSE = {
        {"Move your feet. The basket goes here.", "Fine. It is there now.", "Good."},
        {"That spot by the fire is taken.", "The fire is big enough for two.", "Hmm."},
        {"You took the last of the water.", "There is more at the stream. The walk is not far.", "Then walk it."},
        {"Do it properly or do not do it at all.", "It is done. Check for yourself.", "Checked. It will hold."},
    };
    private static final String[][] JOKE = {
        {"What do you call a fish with no eyes?", "Do not —", "A fsh. ...All right, that one was terrible.", "Terrible is the right word."},
        {"If the rescue ship comes tomorrow, what will you miss most?", "The cooking, obviously. Five-star fish, every night.", "Five-star fish and a bed made of sand."},
        {"You know what this island needs? A coffee shop.", "With a view of the sea and no customers at all.", "Best coffee shop in the world. Only coffee shop in the world."},
        {"Race you to the stream?", "You always win. The knees, remember?", "Then a slow race. A dignified race."},
    };
    private static final String[][] KID = {
        {"Why is the sea so loud at night?", "The waves are bigger after dark. The moon pulls them in.", "The moon does that? The moon is strong.", "Strong enough to move the whole sea."},
        {"Can fish see people?", "They can see shadows. Stay still and they come closer.", "Like a game of hide and seek?", "Exactly like that. And the fish always lose."},
        {"When do the boats come back?", "Soon, little one. The grown-ups are working on it every day.", "Working on the big boat?", "Working on the big boat. And the fire, and the food. All of it."},
        {"What is that bird doing?", "Looking for breakfast, same as everyone.", "Does it have a name?", "Not yet. Want to give it one?"},
        {"Why does the fire crackle like that?", "The wood is talking. Dry wood pops, wet wood hisses.", "Listen — that one just popped twice!"},
        {"Can a crab bite?", "It can pinch. Best to watch with eyes, not fingers.", "Eyes, not fingers. Got it."},
    };
    private static final String[][] COMFORT = {
        {"It helps, talking like this.", "It does. The nights feel shorter after a good talk.", "Then talk more. The night is long."},
        {"You do not have to carry it alone, you know.", "Maybe. Some days it still feels that way.", "Some days. Not today, though."},
        {"Breathe. The fire is lit, the food is cooking. Today is all right.", "Today is all right. Say it again tomorrow?", "Tomorrow, and the day after."},
        {"Stay a while. No need to rush off.", "A while, then. The work can wait.", "The work always waits. People should not have to."},
    };

    // ------------------------------------------------------------ moments

    /** Pick one small visible moment for this person. */
    private static String pickMoment(Sim sim, Person p) {
        String name = p.firstName;
        // Children: play and questions, not adult habits.
        if (p.ageYears >= 1 && p.ageYears < 13) {
            String[] kid = {
                name + " builds a tiny tower of shells, knocks it down, and builds it again.",
                name + " asks why the crabs walk sideways, and nobody has a good answer.",
                name + " chases a butterfly across the sand, laughing the whole way.",
                name + " draws a house in the sand, with a door, windows, and a dog.",
                name + " counts the waves out loud, and loses count, and starts again.",
                name + " finds a crab shell and wears it like a hat for the rest of the afternoon.",
                name + " tries to skip a stone and gets three skips, then tells everyone about it.",
                name + " collects the smoothest pebbles on the beach into a careful little pile.",
                name + " pretends a stick is a sword and guards the camp from imaginary pirates.",
                name + " sings a made-up song about the sea, very loudly, and very off-key.",
            };
            return Phrasing.pickLogOrNull(sim, kid);
        }
        // A person's own habits, when they have one: the small repeated
        // behaviours from their personality, in their own words.
        // v1.8.12 W8 (uniqueness TIER 1): at 35% each habit line fired
        // ~5-9x/30d on a single base. 12% keeps the habit visible
        // (~1-2 habit moments a day camp-wide) with each base ~2x/30d.
        // v1.8.12 W8 (placeholder leak, same class as Thoughts.pickLine):
        // the habit was picked by a raw RNG draw with NO base check at
        // all, so "Kevin plans routes in his head, even here." fired
        // 5-6x in 30 days. Scan the habits (one draw for the start) and
        // take the first whose full line was not used within 7 days;
        // when every habit is retired, fall through to the generic pool
        // below instead of repeating one.
        if (!p.mind.personality.habits.isEmpty() && sim.aliveRng.chance(0.12)) {
            int hStart = sim.aliveRng.nextInt(p.mind.personality.habits.size());
            for (int i = 0; i < p.mind.personality.habits.size(); i++) {
                String habit = p.mind.personality.habits.get(
                        (hStart + i) % p.mind.personality.habits.size());
                String habitLine = name + " " + habit + ".";
                if (!Phrasing.baseUsed(sim, habitLine)) return habitLine;
            }
        }
        // v1.6.2 uniqueness: pronouns come from the person, never a bare
        // singular "they" — "lifts their face" for Daniel is wrong.
        // v1.8.12 W4 (audit-1 gap 7): moments are gated on activity and
        // place — a fire moment only at camp by a lit fire, a water
        // moment only at the water, a jungle moment only in the jungle.
        // The camp is the beach; the fire is there.
        String he = Phrasing.subj(p), his = Phrasing.poss(p);
        // The tracked location lags one activity behind (see
        // stripStalePlaceSuffix), so the ACTIVITY wins over the
        // location: a hunter whose location flipped back to camp is
        // still in the jungle, and gets no beach or fire moment.
        boolean jungleWork = p.activity == Types.Activity.FORAGE || p.activity == Types.Activity.HUNT
                || p.activity == Types.Activity.EXPLORE || p.activity == Types.Activity.GATHER_HERBS
                || p.activity == Types.Activity.CLIMB;
        boolean atCamp = !jungleWork && p.location == Types.Place.BEACH;
        boolean atWater = !jungleWork && (p.location == Types.Place.BEACH || p.location == Types.Place.COVE
                || p.location == Types.Place.STREAM || p.location == Types.Place.SPRING
                || p.activity == Types.Activity.FISH || p.activity == Types.Activity.SWIM
                || p.activity == Types.Activity.COLLECT_WATER || p.activity == Types.Activity.MAKE_SALT);
        boolean inJungle = p.location == Types.Place.JUNGLE || jungleWork;
        boolean working = isWorkActivity(p.activity);
        java.util.List<String> allowed = new java.util.ArrayList<>();
        // Anywhere: the sky, a laugh, a pause.
        allowed.add(name + " bursts out laughing — at a joke only " + he + " heard, or at nothing at all.");
        allowed.add(name + " stops what " + he + " is doing to watch a bird cross the sky.");
        allowed.add(name + " watches the clouds pile up over the jungle and wonders if it will rain.");
        allowed.add(name + " stretches, slow, like a cat in the sun, and gets back to it.");
        allowed.add(name + " lifts " + his + " face to the wind — rain, coming, or just the sea.");
        allowed.add(name + " smiles at something nobody else saw.");
        allowed.add(name + " sniffs the air, like rain, and looks up at the clouds.");
        allowed.add(name + " rubs " + his + " sore shoulders and rolls " + his + " neck, slow.");
        allowed.add(name + " counts the days on " + his + " fingers, then gives up and goes back to work.");
        allowed.add(name + " hums a tune nobody recognises and cannot remember where " + he + " learned it.");
        allowed.add(name + " stands still for a while, listening to a bird sing over the stream.");
        allowed.add(name + " watches a butterfly drift past, slow, like it has all the time in the world.");
        allowed.add(name + " yawns wide, covers " + his + " mouth too late, and grins at whoever saw.");
        allowed.add(name + " picks at a loose thread on " + his + " shirt, then gives up and leaves it.");
        if (working) {
            allowed.add(name + " hums a song from home while " + he + " works, off-key and unbothered.");
            allowed.add(name + " wipes sweat from " + his + " forehead with the back of a hand and keeps going.");
            allowed.add(name + " ties " + his + " hair back with a strip of fibre and gets back to work.");
            allowed.add(name + " finds a stick that is just the right shape and keeps it for later.");
            allowed.add(name + " stops mid-task to stretch " + his + " back, hands on " + his + " hips, then carries on.");
            allowed.add(name + " sharpens a stick with a stone, slow and careful, like it matters.");
            allowed.add(name + " wipes " + his + " hands on " + his + " trousers and looks at the work so far, pleased.");
            allowed.add(name + " takes a drink of water, slow, like it is the best thing " + he + " has ever tasted.");
        }
        if (atCamp && sim.island.fireLit) {
            allowed.add(name + " pokes the fire with a stick, watching the sparks rise.");
            allowed.add(name + " feeds the fire a small log and watches it catch, satisfied.");
            allowed.add(name + " holds " + his + " hands out to the fire, warming them, eyes half closed.");
            allowed.add(name + " stirs the embers with a stick until the coals glow bright again.");
        }
        if (atWater) {
            allowed.add(name + " stands at the water's edge for a while, just looking out at the sea.");
            allowed.add(name + " sits down mid-task, just to listen to the waves for a minute.");
            allowed.add(name + " turns a smooth shell over in " + his + " hands, feeling the ridges.");
            allowed.add(name + " finds a feather on the sand and tucks it behind " + his + " ear for the rest of the day.");
            allowed.add(name + " kicks a pebble along the sand, not really going anywhere.");
            allowed.add(name + " picks up a shell, holds it to " + his + " ear, and grins.");
            allowed.add(name + " traces a shape in the sand with a toe, then smooths it away.");
            allowed.add(name + " watches a crab sidestep across the sand and laughs quietly.");
            // v1.8.12 W8: this line lived in the anywhere pool and fired
            // while hunting in the jungle (ProbeV1812Social (d) flags
            // "sand" as a water/beach word). Sand belongs at the water.
            allowed.add(name + " kicks at the sand, scuffing a little pattern, then smooths it away with " + his + " foot.");
            allowed.add(name + " shades " + his + " eyes and scans the horizon, just in case.");
            allowed.add(name + " lets the waves wash over " + his + " feet and stands there, not moving, just feeling it.");
            allowed.add(name + " skips a flat stone across the water and counts the hops under " + his + " breath.");
            allowed.add(name + " finds a piece of sea glass, smooth and green, and slips it into " + his + " pocket.");
            allowed.add(name + " watches the tide come in, slow and sure, and times " + his + " breathing to it.");
            allowed.add(name + " dangles " + his + " feet in the shallows and kicks, just a little, like a kid.");
        }
        if (inJungle) {
            allowed.add(name + " stops to listen to the jungle, holding very still, then moves on.");
            allowed.add(name + " brushes a leaf aside and finds a fruit nobody else spotted.");
            allowed.add(name + " ducks under a low branch and comes up on the other side, grinning.");
            allowed.add(name + " picks a flower and tucks it behind " + his + " ear, just because.");
            allowed.add(name + " stops to watch a lizard sun itself on a rock, perfectly still.");
            allowed.add(name + " pushes through the ferns and finds a clearing nobody else has seen.");
        }
        // v1.8.12 W8 (uniqueness TIER 1): moments are logged lines, so
        // they pick through pickLog (rolling 7-day base retirement) —
        // the forever gate retired the small pools within days.
        return Phrasing.pickLogOrNull(sim, allowed.toArray(new String[0]));
    }

    // ------------------------------------------------------------ sentence helpers

    /** The activity's target person, when it names someone living. */
    private static Person targetPerson(Sim sim, Person p) {
        if (sim == null || p == null || p.activityTargetId < 0) return null;
        Person t = sim.getPerson(p.activityTargetId);
        return (t != null && t.alive) ? t : null;
    }

    /** Plain place phrase for the person's current location. */
    private static String placePhrase(Types.Place place) {
        if (place == null) return "on the beach";
        switch (place) {
            case BEACH: return "on the beach";
            case JUNGLE: return "in the jungle";
            case STREAM: return "by the stream";
            case SPRING: return "at the spring";
            case CAVE: return "in the cave";
            case HILLTOP: return "on the hilltop";
            case CLIFFS: return "on the cliffs";
            case COVE: return "in the cove";
            case CRATER: return "in the crater";
            case FAR_BEACH: return "on the far beach";
            case MANGROVE: return "in the mangrove";
            case VALLEY: return "in the valley";
            case OLD_SETTLEMENT: return "in the old settlement";
            case FALLS: return "at the falls";
            case SIGNAL_POINT: return "on the signal point";
            case DEEP_JUNGLE: return "in the deep jungle";
            default: return "on the beach";
        }
    }

    /** " on the beach" — empty when the sentence already says where. */
    private static String placeSuffix(String place) {
        return place == null || place.isEmpty() ? "" : " " + place;
    }

    /** Canonical place suffixes placePhrase() can append. */
    private static final String[] CANONICAL_PLACES = {
            "on the beach", "in the jungle", "by the stream", "at the stream",
            "at the spring", "in the cave", "on the hilltop", "on the cliffs", "in the cove",
            "in the crater", "on the far beach", "in the mangrove", "in the valley",
            "in the old settlement", "at the falls", "on the signal point", "in the deep jungle"};
    /** Words that show a sentence already states a place of its own. */
    private static final String[] PLACE_WORDS = {
            "jungle", "beach", "stream", "spring", "cave", "hilltop", "cliffs",
            "cove", "fire", "sand", "shallows", "sea", "trees", "shade", "water",
            "valley"};

    /**
     * v1.6.2 integration: drop a trailing canonical place suffix when
     * the sentence already contains a place word — the tracked location
     * lags one activity behind, so keeping it produces lines like
     * "looking for fruit in the jungle on the beach". Pure function of
     * the sentence, so no flicker. Returns the sentence unchanged when
     * it names no place (the suffix is then the only location info).
     */
    private static String stripStalePlaceSuffix(String s) {
        if (s == null) return s;
        for (String suffix : CANONICAL_PLACES) {
            if (s.endsWith(" " + suffix)) {
                String head = s.substring(0, s.length() - suffix.length() - 1);
                for (String w : PLACE_WORDS) {
                    if (head.contains(w)) return head;
                }
                return s;
            }
        }
        return s;
    }

    /** IDLE is a pause, not a blank. v1.7.3 sleep coherence (render
     *  dedup): IDLE used to pick one of 4 phrases by (hour + id), so
     *  two people idle at the same hour with ids 4 apart read
     *  identically. It now routes through the same deduped variant()
     *  as every other activity, with 6 options. */
    private static String idlePhrase(Sim sim, Person p) {
        String rest = sim.island.fireLit ? "is sitting by the fire, catching " + Phrasing.poss(p) + " breath"
                : "is sitting in the shade, catching " + Phrasing.poss(p) + " breath";
        return variant(sim, p, rest,
                "is standing at the water's edge, looking out at the sea",
                "is taking a quiet moment to themselves",
                "is sitting with the others, saying nothing for a while",
                "is watching the waves roll in",
                "is sitting in the sand, doing nothing for a while");
    }

    /**
     * Sentences for activity details that carry more than the activity
     * enum does (a child following an adult, playing, sitting alone at
     * the cliffs, lying down in pain). Null when the enum template is
     * the better sentence.
     */
    private static String detailSentence(Sim sim, Person p) {
        String d = p.activityDetail;
        if (d == null || d.isEmpty()) return null;
        String name = p.firstName;
        String place = placePhrase(p.location);
        Person target = targetPerson(sim, p);
        if (d.contains("plays with sticks")) return name + " " + variant(sim, p,
                "is playing with sticks and shells",
                "is playing with sticks in the sand",
                "is stacking sticks and shells") + placeSuffix(place);
        // A child following an adult, or staying close: decideChild writes
        // the name into the detail but does not set activityTargetId, so
        // read the name out of the detail text itself.
        if (d.startsWith("follows ")) {
            String who = detailName(d, "follows ", " around");
            if (who != null) {
                // "they" here is the followed adult, not the follower.
                Person followed = null;
                for (Person q : sim.people) {
                    if (q.firstName.equals(who)) { followed = q; break; }
                }
                String does = followed == null ? "they do"
                        : Phrasing.subj(followed) + " does";
                // v1.7.3: variants, not one fixed form — two children
                // following the same adult read identically otherwise.
                return name + " " + variant(sim, p,
                        "is following " + who + " around, watching everything " + does,
                        "is trailing after " + who + ", watching everything " + does,
                        "is sticking close to " + who + ", watching everything " + does);
            }
        }
        if (d.startsWith("stays close to ")) {
            String who = detailName(d, "stays close to ", ".");
            if (who != null) return name + " " + variant(sim, p,
                    "is staying close to " + who,
                    "is sticking close to " + who,
                    "is keeping close to " + who);
        }
        // v1.7.3: every fixed detail sentence below used to be one
        // string, so two people in the same state read identically
        // (the "is lying down, resting" pile-up across 8 sleepers).
        // Each now has variants through the same deduped variant() as
        // the activity sentences.
        if (d.contains("sits alone at the cliffs")) return name + " " + variant(sim, p,
                "is sitting alone at the cliffs, away from the camp",
                "is sitting alone at the cliffs, watching the sea",
                "is sitting alone on the cliffs, thinking");
        if (d.contains("sits alone, staring")) return name + " " + variant(sim, p,
                "is sitting alone, staring at nothing",
                "is sitting alone, staring out at the water",
                "is sitting alone, lost in thought",
                "is sitting alone, staring at the sea",
                "is sitting alone, staring at the sand",
                "is sitting alone, saying nothing");
        if (d.contains("keeps to themself")) return name + " " + variant(sim, p,
                "is keeping to themself today",
                "is keeping to themself, saying little",
                "is keeping to themself for now",
                // v1.8.3: pool widened 3 -> 6 — G5 makes withdrawal
                // common (PTSD, postpartum, bipolar low), so four
                // people can hold this detail at once and a 3-pool
                // exhausts (ProbeSleepCoherence caught Marcus + Sophie
                // sharing "for now" with a group of 4). Same class as
                // the v1.8.2 BUILD_RAFT 6 -> 12 widening.
                "is keeping to themself, deep in thought",
                "is keeping to themself, needing the quiet",
                "is keeping to themself and not talking much");
        // "lies down" is SLEEP (exhausted) or REST (in pain): let the
        // activity's own variant pool carry it, so sleepers and resters
        // are deduped like everyone else instead of sharing one fixed
        // "is lying down, resting" across the whole camp.
        if (d.contains("lies down")) return null;
        if (d.contains("naps")) {
            // A nap IS sleep: when the activity is SLEEP the sleep
            // variants carry it (the probe requires a sleep core for
            // a sleeping person). The nap variants are for a doze
            // while resting awake.
            if (p.activity == Types.Activity.SLEEP) return null;
            return name + " " + variant(sim, p,
                    "is napping", "is dozing", "is having a nap") + placeSuffix(place);
        }
        if (d.contains("sits by the fire to get warm")) return name + " " + variant(sim, p,
                "is sitting by the fire to get warm",
                "is warming up by the fire",
                "is sitting close to the fire, warming up");
        if (d.contains("stays close to")) return name + " " + variant(sim, p,
                "is staying close to camp",
                "is staying near the camp",
                "is not straying far from camp");
        return null;
    }

    /** Name between a prefix and a terminator inside a detail string, or null. */
    private static String detailName(String detail, String prefix, String terminator) {
        if (!detail.startsWith(prefix)) return null;
        String rest = detail.substring(prefix.length());
        int end = rest.indexOf(terminator);
        if (end <= 0) return null;
        String who = rest.substring(0, end).trim();
        return who.isEmpty() ? null : who;
    }
}

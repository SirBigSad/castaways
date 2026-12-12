package com.castaway.sim.engine;

/**
 * Maturity (PG to R): the honest adult range of island life — arguments,
 * physical fights, consensual romance and intimacy, grief and mourning —
 * plus the swearing and plain language real people use when they are hurt,
 * scared, furious or grieving.
 *
 * <p>Design rules, kept deliberately narrow:
 * <ul>
 *   <li>Everything is caused, never random: an argument has a cause
 *       (food, fire, work, water); a fight only escalates an argument
 *       that already went badly; intimacy only happens between two
 *       consenting adults whose affinity and trust have genuinely grown
 *       over weeks; mourning follows a real death.</li>
 *   <li>Frequencies are modest: a fight is rare and memorable, intimacy
 *       is rare and tender. Cooldowns (per person, persisted) enforce it:
 *       2 days between arguments, 14 days between fights, 7 days
 *       between intimate moments.</li>
 *   <li>Nothing explicit, ever: intimacy is fade-to-black — the log
 *       records that it happened and how they felt, never detail.</li>
 *   <li>Nothing gratuitous: swearing appears in the moments real people
 *       swear (pain, fear, frustration, arguments, grief), not as garnish.</li>
 *   <li>Feeds the thoughts system through state it already reads:
 *       fights drop affinity, so resentment thoughts follow; intimacy
 *       raises affinity and trust, so attraction and hope follow; a death
 *       raises grief, so grief thoughts follow. No thought code is
 *       touched here.</li>
 *   <li>Varied phrasing: argument, fight, intimacy and mourning lines
 *       are composed from independent parts (cause × outburst ×
 *       aftermath, etc.) and always name the people involved, so the
 *       same line does not repeat in a run.</li>
 *   <li>Determinism: all randomness flows through {@code sim.rng}.
 *       No balance numbers are changed here — the existing affinity,
 *       stress and health effects are reused as-is.</li>
 * </ul>
 */
public final class Maturity {

    private Maturity() {}

    /** Days (in minutes) one person must wait between arguments. */
    private static final long ARGUMENT_COOLDOWN = 2L * Sim.DAY_MINUTES;
    /** Days between physical fights for one person. */
    private static final long FIGHT_COOLDOWN = 14L * Sim.DAY_MINUTES;
    /** Days between intimate moments for one person. */
    private static final long INTIMACY_COOLDOWN = 5L * Sim.DAY_MINUTES;
    /** Intimacy cannot happen before this much island time has passed:
     *  the relationship has to have grown, not just sparked. */
    private static final long INTIMACY_EARLIEST = 14L * Sim.DAY_MINUTES;
    /** Mutual affinity needed before intimacy is on the table. Measured:
     *  the warmest pair in a 30-day run reaches 39–47, so 40 is earned
     *  but reachable; it is also where attraction thoughts already fire. */
    private static final double INTIMACY_AFFINITY = 40;
    /** Mutual trust needed before intimacy. Measured: best pair reaches
     *  14–21 in 30 days, so 12 is earned but reachable. */
    private static final double INTIMACY_TRUST = 12;
    /** Mutual affinity at or below which an argument can turn physical.
     *  The threshold is −10 — not −15: measured, with arguments at their
     *  honest frequency (a few per month), pairs almost never fall as far
     *  as −15 — the friendly tide (+3 a chat) pulls them back up — so −10
     *  is where a real grudge lives: two rows from neutral, one row for a
     *  pair who disliked each other from day one. */
    // v1.5 E3: the old comment led with "almost never reach −15", which
    // read as if −15 were the threshold; the code has always used −10.
    private static final double FIGHT_AFFINITY = -10;
    /** Chance an argument that qualifies escalates into a fight. */
    private static final double FIGHT_CHANCE = 0.30;
    /** Chance a friendly moment between two close adults becomes intimate. */
    private static final double INTIMACY_CHANCE = 0.35;
    /** v1.9.1 L4: dusk chance for a couple who share a standing
     *  household — they live together, eat together, sleep under the
     *  same roof, so the night together comes three times as often.
     *  The base dusk 0.10 below is the settled v1.6 constant and is
     *  untouched for everyone else; this is a new-system interaction,
     *  not a retune. More ACTS, not a higher conception chance — the
     *  conception roll in Fertility is unchanged, no gates are lowered,
     *  and no babies are spawned. */
    private static final double HOUSEHOLD_DUSK_CHANCE = 0.30;
    /** Chance a partner notices an infidelity. */
    private static final double JEALOUSY_NOTICED_CHANCE = 0.5;

    /**
     * v1.6 customs: noticing is place- and shelter-aware, not a flat
     * coin flip. A partner who shares the cheater's place — sleeping
     * under the same shelter — almost always notices; a partner
     * elsewhere on the island usually does not. The old flat 0.5
     * measured ~0 jealousy per seed-year because an affair also needs
     * its own 0.12 roll first; sharing a shelter now lifts the notice
     * rate where the affair actually happens (evenings, at camp).
     */
    private static double noticeChance(Sim sim, Person partner, Person cheater) {
        if (partner.location == cheater.location) {
            return sim.island.hasShelter() ? 0.85 : 0.60;
        }
        return 0.20;
    }

    // ------------------------------------------------------------ line picker

    /** Pick one line from a pool, using the world RNG (deterministic).
     *  v1.6.2 uniqueness: routed through Phrasing.pick — still exactly
     *  one sim.rng draw, then a scan for a line not yet used in this
     *  save, so the same argument/health line cannot repeat verbatim. */
    public static String var(Sim sim, String... lines) {
        return Phrasing.pick(sim, sim.rng, lines);
    }

    private static String pick(Sim sim, String[] pool) {
        return Phrasing.pick(sim, sim.rng, pool);
    }

    /**
     * Compose a line; if that exact text is already in the log, compose
     * again (up to 8 tries). Composed lines name the people involved and
     * combine independent parts, so a collision is rare — but "the same
     * line twice in a run" is a defect for this feature, so the check is
     * mechanical, not left to luck. Cheap: these events are rare.
     */
    private static String unique(Sim sim, java.util.function.Supplier<String> compose) {
        String line = compose.get();
        for (int i = 0; i < 8 && logContains(sim, line); i++) line = compose.get();
        return line;
    }

    private static boolean logContains(Sim sim, String text) {
        for (EventLog.Entry e : sim.log.entries()) {
            // v1.6.2 uniqueness: a stored entry may carry a detail tail
            // appended by the log guard, so match by prefix as well as
            // exactly — otherwise the tail defeats this check.
            if (text.equals(e.text) || e.text.startsWith(text + " ")) return true;
        }
        return false;
    }

    private static String fill(String template, Person a, Person b) {
        // v1.6.2 uniqueness: {apro}/{bpro} (+ poss/obj/capitalised) are
        // the two people's pronouns — a bare "they" for one named person
        // is a defect. Pair-level "they" (both of them) stays as-is.
        return template.replace("{a}", a.firstName).replace("{b}", b.firstName)
                .replace("{aproCap}", Phrasing.subjCap(a)).replace("{apro}", Phrasing.subj(a))
                .replace("{aposs}", Phrasing.poss(a)).replace("{aobj}", Phrasing.obj(a))
                .replace("{bproCap}", Phrasing.subjCap(b)).replace("{bpro}", Phrasing.subj(b))
                .replace("{bposs}", Phrasing.poss(b)).replace("{bobj}", Phrasing.obj(b));
    }

    // -------------------------------------------------------------- arguments

    /** Are these two primed to argue? Hungry, thirsty or sleepless, and
     *  stressed, short-tempered, already on bad terms, or just prickly
     *  people (high neuroticism, low agreeableness) rubbing each other
     *  the wrong way. Measured: the old gate (hunger &lt; 35 and stress
     *  &gt; 60) never fired in 30 days across five seeds — people eat
     *  before they get that hungry and stress rarely climbs that high —
     *  so the thresholds below are set where the states actually occur.
     *  The 0.25 chance and 2-day cooldown still keep arguments occasional. */
    public static boolean tensePair(Sim sim, Person a, Person b) {
        boolean needy = a.body.hunger < 50 || b.body.hunger < 50
                || a.body.thirst < 45 || b.body.thirst < 45
                || a.body.sleep < 35 || b.body.sleep < 35;
        boolean shortFuse = a.mind.stress > 40 || b.mind.stress > 40
                || a.quickTemper || b.quickTemper
                || a.affinityTo(b.id) < 0 || b.affinityTo(a.id) < 0
                || a.mind.agreeableness < 60 || b.mind.agreeableness < 60
                || (a.mind.neuroticism > 55 && a.mind.agreeableness < 55)
                || (b.mind.neuroticism > 55 && b.mind.agreeableness < 55);
        return needy && shortFuse;
    }

    /** The living adult this person likes most (one-way affinity ≥ 25),
     *  or null. Evening company is chosen, not random: people seek out
     *  the person they are closest to. */
    public static Person closestOther(Sim sim, Person p) {
        Person best = null;
        double bestAff = 25;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            // v1.8.12 W8 (W1 leftover): away people are skipped at source.
            if (Escape.isAway(sim, q.id)) continue;
            double aff = p.affinityTo(q.id);
            if (aff > bestAff) {
                bestAff = aff;
                best = q;
            }
        }
        return best;
    }

    /** The living adult this person is most on bad terms with and primed
     *  to argue with, or null. Only a genuine grudge qualifies (mutual
     *  affinity ≤ −10): ordinary friction is for the socialize path. */
    public static Person mostTenseOther(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        if (now - p.lastArgumentMinute < ARGUMENT_COOLDOWN) return null;
        Person worst = null;
        double worstAff = -10;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            // v1.8.12 W8 (W1 leftover): away people are skipped at source.
            if (Escape.isAway(sim, q.id)) continue;
            if (now - q.lastArgumentMinute < ARGUMENT_COOLDOWN) continue;
            double aff = Math.min(p.affinityTo(q.id), q.affinityTo(p.id));
            if (aff < worstAff && tensePair(sim, p, q)) {
                worstAff = aff;
                worst = q;
            }
        }
        return worst;
    }

    private static boolean causeFits(Sim sim, String cause) {
        long day = sim.dayNumber();
        if (cause.contains("raft")) return day >= 100;
        if (cause.contains("any more") || cause.contains("ever come")) return day >= 30;
        if (cause.contains("last night") || cause.contains("again")) return day >= 2;
        if (cause.contains("tools")) return day >= 5;
        return true;
    }

    private static final String[] ARGUMENT_CAUSES = {
        "who ate the last of the fish",
        "the fire going out again",
        "who does the work around here",
        "how little water there is left",
        "whether to move the camp up the beach",
        "the way the food is shared out",
        "who left the tools out in the rain",
        "the snoring last night",
        "who gets to sleep in the dry spot",
        "whether the fish are even worth the effort any more",
        // v1.6 escape: the raft is something to argue about, too.
        "whether the raft is worth the wood",
        "whether anyone will ever come for them",
    };

    private static final String[] ARGUMENT_OUTBURSTS = {
        "I'm doing everything around here and you know it.",
        "Don't talk to me like I'm one of your kids.",
        "Jesus Christ, will you just listen for once?",
        "For fuck's sake, I said I was sorry — what more do you want?",
        "I'm sick of this. I'm sick of all of it.",
        "You think you're the only one who's tired? Look around.",
        "God damn it, I told you not to touch that.",
        "Fine. Do it yourself, then. See how far you get.",
        "I didn't ask to be stuck here with you, you know.",
        "Shut up. Just shut up for five minutes.",
    };

    private static final String[] ARGUMENT_AFTERMATHS = {
        "They didn't speak for the rest of the evening.",
        "It ended with both of them walking off in opposite directions.",
        "The others pretended not to have heard any of it.",
        "It went quiet after that, the bad kind of quiet.",
        "Neither of them apologised. Not yet, anyway.",
        "It hung in the air for hours afterwards, like smoke that wouldn't clear.",
    };

    /**
     * An argument between two people, with a cause, something actually
     * said, and an aftermath. Effects are the pre-existing ones
     * (affinity −6 each way, stress +10 each) — only the words are new.
     * May escalate into a fight; returns true if it did.
     */
    public static boolean argument(Sim sim, Person a, Person b) {
        if (a == null || b == null || !a.alive || !b.alive) return false;
        long now = sim.elapsedMinutes;
        a.lastArgumentMinute = now;
        b.lastArgumentMinute = now;
        // A bad argument between people already on terrible terms can
        // turn physical — and, rarely, any heated row can: most real
        // fights are not between long-time enemies, they erupt from one
        // bad moment. The base chance is small (0.10); a real grudge
        // escalates at FIGHT_CHANCE. Never involving a pregnant person
        // or someone already weak, and never more than once a fortnight.
        double mutualAff = Math.min(a.affinityTo(b.id), b.affinityTo(a.id));
        double escalation = mutualAff <= FIGHT_AFFINITY ? FIGHT_CHANCE : 0.10;
        boolean canFight = a.body.overallHealth() > 50 && b.body.overallHealth() > 50
                && !a.pregnant && !b.pregnant
                && now - a.lastFightMinute >= FIGHT_COOLDOWN
                && now - b.lastFightMinute >= FIGHT_COOLDOWN;
        if (canFight && sim.rng.chance(escalation)) {
            fight(sim, a, b);
            return true;
        }
        Person speaker = sim.rng.chance(0.5) ? a : b;
        // The supplier must stay pure (no memories, no state): unique()
        // may call it several times before settling on an unused line.
        final String[] chosenCause = new String[1];
        String line = unique(sim, () -> {
            String cause = pick(sim, ARGUMENT_CAUSES);
            // v2.0: only things that exist yet. Nobody argues about a raft on the first morning.
            for (int tries = 0; tries < 6 && !causeFits(sim, cause); tries++) cause = pick(sim, ARGUMENT_CAUSES);
            if (!causeFits(sim, cause)) cause = "who does the work around here";
            chosenCause[0] = cause;
            String outburst = pick(sim, ARGUMENT_OUTBURSTS);
            String aftermath = pick(sim, ARGUMENT_AFTERMATHS);
            return a.firstName + " and " + b.firstName + " argued about " + cause + ". "
                    + speaker.firstName + " said, \"" + outburst + "\" " + aftermath;
        });
        a.mind.remember("The argument with " + b.firstName + " about " + chosenCause[0] + ".");
        b.mind.remember("The argument with " + a.firstName + " about " + chosenCause[0] + ".");
        a.changeAffinity(b.id, -6);
        b.changeAffinity(a.id, -6);
        a.mind.stress = Mind.clamp(a.mind.stress + 10);
        b.mind.stress = Mind.clamp(b.mind.stress + 10);
        // v1.4 relationships: record the texture — resentment grows both
        // ways, and the argument feeds each person's inner conflicts.
        sim.relationships.noteArgument(sim, a, b);
        sim.log(now, EventLog.SOCIAL, a.id, line);
        return false;
    }

    // ----------------------------------------------------------------- fights

    private static final String[] FIGHT_OPENERS = {
        "It started with a shove, and then it wasn't a shove any more.",
        "{a} swung first. {b} didn't back down.",
        "One shove turned into a proper fight before anyone could stop it.",
        "{b} grabbed {a}'s arm and {a} lashed out.",
        "It went from shouting to hitting in about three seconds.",
    };

    private static final String[] FIGHT_INJURIES = {
        "{loser} came away with a split lip and blood on {loserPoss} chin.",
        "{loser} ended up on the sand with bruised ribs, winded and furious.",
        "{loser} got a black eye for {loserPoss} trouble.",
        "{loser} nursed a swollen hand and a cut knuckle for days after.",
        "Both of them were bleeding a little by the time it stopped — a cut lip each, matching.",
    };

    private static final String[] FIGHT_WITNESSES = {
        "{witness} pulled them apart, shaking.",
        "The others stood frozen until it was over.",
        "{witness} got between them and took an elbow for it.",
        "Nobody wanted to get in the middle of it. Eventually {witness} did.",
    };

    /**
     * A physical fight. Rare, ugly, and consequential: real injuries,
     * a big affinity and trust hit both ways, fear all round, and the
     * witnesses remember it. Never fatal on its own — the injuries are
     * bruises and cuts, and they heal (or infect) through the normal
     * condition machinery.
     */
    public static void fight(Sim sim, Person a, Person b) {
        long now = sim.elapsedMinutes;
        a.lastFightMinute = now;
        b.lastFightMinute = now;
        a.lastArgumentMinute = now;
        b.lastArgumentMinute = now;
        Person loser = sim.rng.chance(0.5) ? a : b;
        Person winner = loser == a ? b : a;
        // The loser takes the worse of it; the winner is marked too.
        BodyPart hurtPart = pickHurtPart(sim);
        loser.body.damagePart(hurtPart, 12);
        loser.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, hurtPart, 35, now,
                "beaten in a fight with " + winner.firstName));
        if (sim.rng.chance(0.4)) {
            BodyPart cutPart = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
            loser.body.damagePart(cutPart, 8);
            loser.body.addCondition(new BodyCondition(Types.ConditionType.CUT, cutPart, 20, now,
                    "cut in a fight with " + winner.firstName));
        }
        BodyPart winnerPart = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
        winner.body.damagePart(winnerPart, 5);
        winner.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, winnerPart, 15, now,
                "bruised in a fight with " + loser.firstName));
        a.changeAffinity(b.id, -18);
        b.changeAffinity(a.id, -18);
        a.changeTrust(b.id, -12);
        b.changeTrust(a.id, -12);
        a.mind.stress = Mind.clamp(a.mind.stress + 15);
        b.mind.stress = Mind.clamp(b.mind.stress + 15);
        a.mind.fear = Mind.clamp(a.mind.fear + 8);
        b.mind.fear = Mind.clamp(b.mind.fear + 8);
        a.mind.remember("The fight with " + b.firstName + ".");
        b.mind.remember("The fight with " + a.firstName + ".");
        // v1.4 relationships: a fight is a betrayal in texture terms —
        // resentment spikes and trust drops further than affinity shows.
        sim.relationships.noteFight(sim, a, b);
        // Witnesses: anyone else at the same place reacts with fear.
        Person witness = null;
        for (Person q : sim.people) {
            if (!q.alive || q.id == a.id || q.id == b.id || Realism.small(q)) continue;
            if (q.location == a.location) {
                q.mind.fear = Mind.clamp(q.mind.fear + 8);
                q.mind.stress = Mind.clamp(q.mind.stress + 5);
                q.mind.remember("The day " + a.firstName + " and " + b.firstName + " fought.");
                if (witness == null) witness = q;
            }
        }
        // The supplier re-picks all three parts on every retry, so a
        // duplicate line gets a genuinely different composition.
        final Person fLoser = loser;
        final Person fWitness = witness;
        String line = unique(sim, () -> {
            String o = fill(pick(sim, FIGHT_OPENERS), a, b);
            String inj = pick(sim, FIGHT_INJURIES).replace("{loser}", fLoser.firstName)
                    .replace("{loserPoss}", Phrasing.poss(fLoser));
            String w = fWitness != null
                    ? pick(sim, FIGHT_WITNESSES).replace("{witness}", fWitness.firstName)
                    : "Nobody was close enough to stop it in time.";
            return a.firstName + " and " + b.firstName + " got into a fight. "
                    + o + " " + inj + " " + w;
        });
        sim.log(now, EventLog.SOCIAL, a.id, line);
    }

    private static BodyPart pickHurtPart(Sim sim) {
        switch (sim.rng.nextInt(4)) {
            case 0: return BodyPart.UPPER_ARM_LEFT;
            case 1: return BodyPart.UPPER_ARM_RIGHT;
            case 2: return BodyPart.CHEST;
            default: return BodyPart.HAND_LEFT;
        }
    }

    // --------------------------------------------------------------- apologies

    private static final String[] APOLOGY_LINES = {
        "{a} found {b} by the fire and said sorry. It wasn't a big speech — just sorry — and {b} accepted it, more or less.",
        "{a} apologised to {b} for what {apro} said. {b} nodded, and something eased between them.",
        "After a day of silence, {a} told {b} {apro} had been out of line. {b} said {bpro} had been out of line too.",
        "{a} sat down next to {b} and said, \"I was wrong. I'm sorry.\" It took {b} a moment. Then they talked, properly, for the first time in days.",
        "{a} brought {b} the first of the cooked fish and didn't say anything about yesterday. {b} understood anyway.",
        "\"I don't want us to be like that,\" {a} told {b}, quietly. \"Not here. Not with everything else.\" {b} agreed.",
    };

    /** Making up after a row: affinity and trust partly restored. */
    public static void apologize(Sim sim, Person a, Person b) {
        if (a == null || b == null || !a.alive || !b.alive) return;
        long now = sim.elapsedMinutes;
        a.changeAffinity(b.id, 7);
        b.changeAffinity(a.id, 7);
        a.changeTrust(b.id, 4);
        b.changeTrust(a.id, 4);
        a.mind.stress = Mind.clamp(a.mind.stress - 5);
        b.mind.stress = Mind.clamp(b.mind.stress - 5);
        a.mind.remember("Making up with " + b.firstName + ".");
        b.mind.remember("Making up with " + a.firstName + ".");
        // v1.4 relationships: an apology eases resentment in texture
        // (it does not erase it — noteApology only partly restores).
        sim.relationships.noteApology(sim, a, b);
        sim.log(now, EventLog.SOCIAL, a.id,
                unique(sim, () -> fill(pick(sim, APOLOGY_LINES), a, b)));
    }

    // ------------------------------------------------------- romance/intimacy

    private static final String[] INTIMACY_SETTINGS = {
        "That night, {a} and {b} slipped away from the fire together, down past the high-tide line where nobody would follow.",
        "Late in the evening, {a} and {b} stayed by the fire long after the others had gone to sleep.",
        "In the quiet after supper, {a} and {b} found a little privacy at the edge of camp.",
        "One warm night, {a} and {b} walked down the beach together and didn't come back for a long while.",
        "{a} and {b} stayed up talking until the fire was embers, and then they didn't talk any more.",
    };

    private static final String[] INTIMACY_TENDERNESS = {
        "They held each other for a long time, and for a little while the island felt like somewhere else entirely.",
        "It was slow and gentle and a little clumsy, and afterwards they lay awake talking in low voices until the fire burned down.",
        "They fell asleep beside each other, and in the morning neither of them wanted to be the first to move.",
        "Nobody said anything about it the next day. Nobody needed to.",
        "For the first time since the boat, {b} laughed like {bpro} meant it.",
        "It wasn't about forgetting where they were. It was about remembering they were still alive.",
    };

    /**
     * A consensual, private moment between two adults — only when the
     * relationship has genuinely earned it (high mutual affinity and
     * trust, built over at least two weeks), both are in a decent state,
     * and it is evening. Fade-to-black: the log records that it
     * happened and how they felt, never explicit detail. Returns true
     * if it happened. A first time makes them partners; being intimate
     * with someone else while partnered can cause jealousy.
     */
    public static boolean maybeIntimacy(Sim sim, Person a, Person b) {
        if (!canBeIntimate(sim, a, b)) return false;
        // v1.7.4 sleep coherence: neither partner may be asleep — the
        // night together needs two people actually up.
        if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) return false;
        // An affair — either of them partnered with someone else — stays
        // possible (it is part of the honest range, and it causes
        // jealousy), but it is much rarer than a night with your own
        // partner: the dusk check already excludes affairs entirely.
        boolean affair = (a.partnerId != -1 && a.partnerId != b.id)
                || (b.partnerId != -1 && b.partnerId != a.id);
        if (!sim.rng.chance(affair ? 0.12 : INTIMACY_CHANCE)) return false; // v1.5 integration: affair chance was 0.05, so with the 50% notice roll jealousy fired ~never in any run; 0.12 keeps affairs rare but possible
        doIntimacy(sim, a, b);
        return true;
    }

    /** Dusk chance for a pair: the settled base 0.10, or the
     *  household rate when the two share a standing household.
     *  Pure state — it draws nothing, so the dusk roll still costs
     *  exactly one draw per passing pair. */
    private static double duskChance(Sim sim, Person a, Person b) {
        PairFormation.Household h = sim.pairFormation.householdOf(sim, a);
        if (h != null && (h.aId == b.id || h.bId == b.id)) return HOUSEHOLD_DUSK_CHANCE;
        return 0.10;
    }

    /** Dusk check (called from {@link Sim#hourly()} at 18:00): warm
     *  pairs who have spent the day together sometimes spend the night
     *  together. This is the reliable path — the decide() evening
     *  paths run rarely, because the day's work absorbs almost every
     *  decision, so a couple that has genuinely grown close would
     *  otherwise almost never get the chance. */
    public static void eveningCheck(Sim sim) {
        if (sim.hourOfDay() != 18) return;
        for (Person a : sim.people) {
            for (Person b : sim.people) {
                if (a.id >= b.id) continue;
                // v1.7.4 sleep coherence: neither partner may be asleep
                // at dusk (an exhausted sleeper does not spend the night
                // with anyone).
                if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) continue;
                // Dusk is for steady couples: an affair with someone
                // else's partner stays possible, but only the slow way —
                // an evening chat (the socialize path), not a nightly roll.
                if ((a.partnerId != -1 && a.partnerId != b.id)
                        || (b.partnerId != -1 && b.partnerId != a.id)) continue;
                // v1.6 integration: the dusk roll was 0.06 and the cooldown
                // 7 days — measured fertile pairs managed only ~8 acts/year
                // each, and whole seeds went a year with zero fertile acts
                // (same-sex pairs spend the cooldowns too), so conceptions
                // ran ~0.3/year against ~3 deaths/year and every colony
                // wiped by year 3. 0.10 / 5 days roughly doubles the act
                // rate; conceptions stay chance-per-act, fade-to-black.
                // v1.9.1 L4: a couple who share a standing household
                // spends the night together more often — see duskChance
                // above. The base 0.10 is unchanged.
                if (canBeIntimate(sim, a, b) && sim.rng.chance(duskChance(sim, a, b))) {
                    doIntimacy(sim, a, b);
                }
            }
        }
    }

    /** Every gate for intimacy except the chance roll, shared by the
     *  socialize path and the dusk check. */
    private static boolean canBeIntimate(Sim sim, Person a, Person b) {
        if (a == null || b == null || !a.alive || !b.alive) return false;
        // v1.5 H2: intimacy is adults only — island-born teenagers grow
        // up first (see Development.isAdult).
        if (a.ageYears < 18 || b.ageYears < 18) return false;
        if (a.pregnant || b.pregnant) return false;
        if (a.motherId == b.id || b.motherId == a.id) return false;
        if (a.mind.isWithdrawing() || b.mind.isWithdrawing()) return false;
        // v2.0: two people have to be in the same place. Both in camp, or both out at the out-camp.
        if (Outpost.living(a) != Outpost.living(b)) return false;
        if (!Outpost.living(a) && (!Realism.inCamp(sim, a) || !Realism.inCamp(sim, b))) return false;
        long now = sim.elapsedMinutes;
        if (now < INTIMACY_EARLIEST) return false;
        if (now - a.lastIntimacyMinute < INTIMACY_COOLDOWN
                || now - b.lastIntimacyMinute < INTIMACY_COOLDOWN) return false;
        double mutualAff = Math.min(a.affinityTo(b.id), b.affinityTo(a.id));
        double mutualTrust = Math.min(a.trustTo(b.id), b.trustTo(a.id));
        if (mutualAff < INTIMACY_AFFINITY || mutualTrust < INTIMACY_TRUST) return false;
        int hour = sim.hourOfDay();
        if (hour < 17 && !sim.isNight()) return false;
        if (a.body.hunger < 35 || b.body.hunger < 35) return false;
        if (a.body.thirst < 30 || b.body.thirst < 30) return false;
        return true;
    }

    /** The intimate moment itself: effects, fade-to-black log line,
     *  partnership, and possible jealousy. Call only after
     *  {@link #canBeIntimate(Sim, Person, Person)}. */
    private static void doIntimacy(Sim sim, Person a, Person b) {
        long now = sim.elapsedMinutes;
        a.lastIntimacyMinute = now;
        b.lastIntimacyMinute = now;
        boolean firstTime = a.partnerId != b.id;
        if (a.partnerId == -1 && b.partnerId == -1 && Math.abs(a.ageYears - b.ageYears) <= 22) {
            a.partnerId = b.id;
            b.partnerId = a.id;
        }
        a.changeAffinity(b.id, 6);
        b.changeAffinity(a.id, 6);
        a.changeTrust(b.id, 4);
        b.changeTrust(a.id, 4);
        a.mind.mood = Mind.clamp(a.mind.mood + 5);
        b.mind.mood = Mind.clamp(b.mind.mood + 5);
        a.mind.hope = Mind.clamp(a.mind.hope + 3);
        b.mind.hope = Mind.clamp(b.mind.hope + 3);
        a.mind.stress = Mind.clamp(a.mind.stress - 8);
        b.mind.stress = Mind.clamp(b.mind.stress - 8);
        a.mind.willToLive = Mind.clamp(a.mind.willToLive + 2);
        b.mind.willToLive = Mind.clamp(b.mind.willToLive + 2);
        a.mind.remember("The night I slept beside " + b.firstName + ".");
        b.mind.remember("The night I slept beside " + a.firstName + ".");
        // v1.4 relationships: intimacy deepens attraction and trust in
        // texture, and sometimes a secret is shared in the quiet after.
        sim.relationships.noteIntimacy(sim, a, b);
        // v1.5 H3: an intimate moment can conceive (fertility window,
        // age, health — see Fertility).
        Fertility.maybeConceive(sim, a, b);
        String line = unique(sim, () -> {
            String s = fill(pick(sim, INTIMACY_SETTINGS), a, b);
            String t = fill(pick(sim, INTIMACY_TENDERNESS), a, b);
            return s + " " + t
                    + (firstTime ? " Something has changed between them, and they both know it." : "");
        });
        // v2.0: a small camp does not announce every couple every night. A first
        // time is always told; after that one line a night at most, and the same
        // two people not again for a fortnight. (Three couples at the same minute,
        // two in the same words, was one evening's log.)
        String pairKey = "together-" + Math.min(a.id, b.id) + "-" + Math.max(a.id, b.id);
        boolean tell = firstTime || (!Phrasing.usedWithin(sim, "together-tonight", Sim.DAY_MINUTES)
                && !Phrasing.usedWithin(sim, pairKey, 14L * Sim.DAY_MINUTES));
        if (tell) { Phrasing.markUsed(sim, "together-tonight"); Phrasing.markUsed(sim, pairKey); }
        if (!tell) {
            // happened, untold
        } else if (Outpost.living(a)) {
            // Out at the out-camp there is no beach to walk down and no camp to notice.
            Outpost.speaking = true;
            try {
                sim.log(now, EventLog.SOCIAL, a.id, "Out at " + Outpost.siteName(sim.outpost.place) + ", with nobody else for miles, "
                        + a.firstName + " and " + b.firstName + " stopped pretending they only came for the fishing."
                        + (firstTime ? " Something has changed between them, and they both know it." : ""));
            } finally { Outpost.speaking = false; }
        } else {
            sim.log(now, EventLog.SOCIAL, a.id, line);
        }
        // Jealousy: if either of them is partnered with someone else and
        // that partner notices, there are consequences.
        maybeJealousy(sim, a, b);
        maybeJealousy(sim, b, a);
    }

    private static void maybeJealousy(Sim sim, Person cheater, Person lover) {
        if (cheater.partnerId == -1 || cheater.partnerId == lover.id) return;
        Person partner = sim.getPerson(cheater.partnerId);
        if (partner == null || !partner.alive) return;
        if (!sim.rng.chance(noticeChance(sim, partner, cheater))) return;
        long now = sim.elapsedMinutes;
        partner.changeAffinity(cheater.id, -15);
        partner.changeAffinity(lover.id, -10);
        cheater.changeAffinity(partner.id, -5);
        partner.mind.stress = Mind.clamp(partner.mind.stress + 12);
        partner.mind.remember("Finding out about " + cheater.firstName + " and " + lover.firstName + ".");
        // v1.4 relationships: jealousy is resentment with a face — it
        // lands on the cheater and on the lover both.
        sim.relationships.noteJealousy(sim, partner, cheater, lover);
        sim.log(now, EventLog.SOCIAL, partner.id,
                partner.firstName + " saw " + cheater.firstName + " and " + lover.firstName
                + " together, and something in " + Phrasing.poss(partner) + " face closed like a door.");
    }

    // ------------------------------------------------------------ grief: burial

    private static final String[] BURIAL_LINES = {
        "The others buried {name} above the high-tide line, under the palms, and marked the spot with stones.",
        "{diggers} dug the grave while the others stood by. Nobody knew any words for it, so they stood in silence instead.",
        "The others laid {name} to rest on the hill above the beach, where the wind comes off the sea.",
        "It took most of the afternoon to bury {name} properly. The others did it properly anyway.",
        "The others buried {name} at dusk, because nobody could stand to do it in the bright morning light.",
        "{diggers} wrapped {name} in a salvaged blanket and buried {nameObj} where the ground was soft.",
    };

    /** The group buries the dead — logged under SOCIAL, not DEATH, so the
     *  "while you were away" death count stays honest. */
    public static void burial(Sim sim, Person dead) {
        if (dead == null) return;
        long now = sim.elapsedMinutes;
        java.util.List<Person> alive = new java.util.ArrayList<>();
        for (Person q : sim.alivePeople()) {
            if (q.ageYears >= 14 && !q.departed && !Escape.isAway(sim, q.id)) alive.add(q); // v2.0 realism (data check 2026-12-09): a baby was named as a gravedigger
        }
        if (alive.isEmpty()) return; // nobody left to bury them
        String diggers = "The others";
        if (alive.size() >= 2) {
            Person d1 = alive.get(sim.rng.nextInt(alive.size()));
            Person d2 = alive.get(sim.rng.nextInt(alive.size()));
            if (d1.id != d2.id) diggers = d1.firstName + " and " + d2.firstName;
            else diggers = d1.firstName;
        } else if (alive.size() == 1) {
            diggers = alive.get(0).firstName;
        }
        final String fDiggers = diggers;
        String line = unique(sim, () -> pick(sim, BURIAL_LINES)
                .replace("{name}", dead.firstName)
                .replace("{nameObj}", Phrasing.obj(dead))
                .replace("{diggers}", fDiggers));
        sim.log(now, EventLog.SOCIAL, dead.id, line);
    }

    // ----------------------------------------------------------- grief: mourning

    private static final String[] MOURNING_CLOSEST = {
        "{m} sat by {d}'s grave for hours and talked to {dObj} as if {dPro} could still hear. Mostly {mPro} just said {dPoss} name, over and over.",
        "{m} hasn't cried yet. {mProCap} keeps saying {mPro} will, later, when there's time. There is never time.",
        "{m} held something of {d}'s — a shirt, a shell — and didn't let go of it all day.",
        "\"I don't know what to say,\" {m} said, looking at {d}'s grave. \"You're just gone. That's it. You're just gone.\"",
        "{m} slept beside {d}'s grave last night, because the shelter felt too empty without {dObj}.",
    };

    private static final String[] MOURNING_CLOSE = {
        "{m} keeps expecting to see {d} by the fire. Then {mPro} remembers, and it hits {mObj} all over again.",
        "{m} told the others a story about {d} tonight, and for a minute it was like {dPro} was still here.",
        "{m} cried, properly, for the first time since the boat. Nobody said anything. There was nothing to say.",
        "\"I keep thinking about the last thing I said to {dObj},\" {m} said. \"I wish it had been something better.\"",
    };

    private static final String[] MOURNING_GENERAL = {
        "{m} stood at {d}'s grave for a long time and said nothing at all.",
        "{m} put a shell on {d}'s grave. It seemed like the right thing to do.",
        "{m} cried quietly, away from the others, and came back wiping {mPoss} face like nothing had happened.",
        "{m} said a few words over {d}'s grave — not a prayer, exactly, just the truth: that {dPro} was here, and now {dPro} is not, and that's not fair.",
    };

    /**
     * Daily: for each death in the last three days, the one or two living
     * people closest to the dead mourn them, in their own words, once.
     * A mourner never mourns the same death twice (their
     * {@code lastMourningMinute} is set past the death minute).
     * The closest bond — partner, or a mother mourning her baby — gets
     * the rawest lines.
     */
    public static void mourn(Sim sim) {
        long now = sim.elapsedMinutes;
        long window = 3L * Sim.DAY_MINUTES;
        // Snapshot: mourning appends to the log, so never iterate it live.
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (e.minute < now - window) continue;
            if (!EventLog.DEATH.equals(e.category)) continue;
            Person dead = sim.getPerson(e.personId);
            if (dead == null) continue;
            long deathMinute = e.minute;
            // Closest living adults first.
            java.util.List<Person> mourners = new java.util.ArrayList<>();
            for (Person p : sim.people) {
                if (!p.alive || p.ageYears == 0 || p.id == dead.id) continue;
                if (p.lastMourningMinute >= deathMinute) continue; // already mourned this death
                mourners.add(p);
            }
            mourners.sort((x, y) -> Double.compare(
                    closeness(y, dead), closeness(x, dead)));
            int count = 0;
            for (Person m : mourners) {
                if (count >= 2) break;
                double close = closeness(m, dead);
                if (close < 15 && count > 0) break; // second mourner must have cared
                if (close < 15 && m.partnerId != dead.id && m.babyId != dead.id
                        && dead.motherId != m.id) continue;
                // v1.7.4 sleep coherence: a sleeping mourner does not
                // mourn out loud — and lastMourningMinute is NOT set, so
                // they can mourn tomorrow, inside the 3-day window.
                if (m.activity == Types.Activity.SLEEP) continue;
                m.lastMourningMinute = now;
                m.mind.remember("Mourning " + dead.firstName + ".");
                String line;
                if (m.partnerId == dead.id || m.babyId == dead.id || dead.motherId == m.id) {
                    line = pick(sim, MOURNING_CLOSEST);
                } else if (close >= 40) {
                    line = pick(sim, MOURNING_CLOSE);
                } else {
                    line = pick(sim, MOURNING_GENERAL);
                }
                line = line.replace("{m}", m.firstName).replace("{d}", dead.firstName)
                        .replace("{mProCap}", Phrasing.subjCap(m)).replace("{mPro}", Phrasing.subj(m))
                        .replace("{mPoss}", Phrasing.poss(m)).replace("{mObj}", Phrasing.obj(m))
                        .replace("{dPro}", Phrasing.subj(dead)).replace("{dPoss}", Phrasing.poss(dead))
                        .replace("{dObj}", Phrasing.obj(dead));
                sim.log(now, EventLog.SOCIAL, m.id, line);
                count++;
            }
        }
    }

    /** How close a living person was to the dead: affinity, plus the
     *  bonds affinity does not capture (partners, mother and child). */
    private static double closeness(Person m, Person dead) {
        double c = m.affinityTo(dead.id);
        if (m.partnerId == dead.id) c = Math.max(c, 90);
        if (m.babyId == dead.id || dead.motherId == m.id) c = Math.max(c, 95);
        return c;
    }
}

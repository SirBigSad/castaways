package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Secrets kept are v1.4; what people <i>do</i> in the dark is v1.5 L10:
 * lying, theft, weapons, and — rarely, heavily gated, and never in
 * graphic detail — murder.
 *
 * <p>This is the darkest corner of the sim, and it is built honestly,
 * not casually. Nothing here is spectacle: the log records behaviour
 * and state only, in plain words, the way a witness would describe it.
 * Every act has consequences that the rest of the sim can read —
 * trust, affinity, resentment, memories, faction tensions, trauma
 * marks — so a lie or a theft is never just a line of text.
 *
 * <ul>
 *   <li><b>lying</b> — a person with something to hide may tell a false
 *       story in conversation (denying they touched the stores, blaming
 *       someone else, false reassurance). The lie is stored with who was
 *       told it; the listener may work it out later, and being found out
 *       costs trust and leaves a betrayal memory and a regret.</li>
 *   <li><b>theft</b> — a hungry person with little conscience may take a
 *       meal from the communal stores into their own reserve, or pick
 *       through someone else's personal store. A witnessed theft names
 *       the thief; an unwitnessed one leaves only a missing meal and a
 *       camp that trusts each other a little less.</li>
 *   <li><b>weapons</b> — a heavy stick (a CLUB tool, owned) or a spear.
 *       Angry, frightened or threatened people take to carrying one;
 *       carrying one is what makes the worst outcome possible.</li>
 *   <li><b>murder</b> — gated hard: a deep grudge (resentment above 70)
 *       or white-hot anger, a weapon in hand, a weak or hated victim,
 *       at most one in six months, a small hourly chance even then.
 *       Witnessed, it is known at once and the killer is driven out;
 *       unwitnessed, the body is found and the truth may surface days
 *       later. The death is logged plainly, with no detail of how —
 *       only that it happened, and what followed.</li>
 * </ul>
 *
 * <p>State lives on {@link Sim#darkDeeds} and persists in JSON with
 * tolerant defaults. All randomness flows through {@code sim.rng}.
 */
public final class DarkDeeds {

    /** One lie told: who told it, to whom, about whom, and whether it
     *  has been found out yet. */
    public static final class Lie {
        public int tellerId;
        public int listenerId;
        public int aboutId;
        public String claim;
        public long minute;
        public boolean discovered;
        public long discoveredMinute = -1;

        public Lie(int tellerId, int listenerId, int aboutId, String claim, long minute) {
            this.tellerId = tellerId;
            this.listenerId = listenerId;
            this.aboutId = aboutId;
            this.claim = claim == null ? "" : claim;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("t", tellerId);
            m.put("l", listenerId);
            m.put("a", aboutId);
            m.put("c", claim);
            m.put("m", minute);
            m.put("d", discovered);
            m.put("dm", discoveredMinute);
            return m;
        }

        public static Lie fromJson(Map<String, Object> m) {
            Lie lie = new Lie(Json.integer(m, "t", -1), Json.integer(m, "l", -1),
                    Json.integer(m, "a", -1), Json.str(m, "c", ""), Json.lng(m, "m", 0));
            lie.discovered = Json.bool(m, "d", false);
            lie.discoveredMinute = Json.lng(m, "dm", -1);
            return lie;
        }
    }

    /** Lies told and not yet found out (found-out ones stay, marked). */
    public final List<Lie> lies = new ArrayList<>();
    /** Thefts per person, by thief id. */
    private final Map<Integer, Integer> theftsByPerson = new HashMap<>();
    /** Diagnostic counters. */
    public int totalLies = 0;
    public int totalLiesFoundOut = 0;
    public int totalThefts = 0;
    public int totalMurders = 0;
    /** Sim minute of the last murder (180-day cooldown). */
    public long lastMurderMinute = -1000000; // long past: no cooldown owed at landfall
    /** An unsolved killing: victim, suspected killer, minute. -1 = none. */
    public int unsolvedVictimId = -1;
    public int unsolvedSuspectId = -1;
    public long unsolvedMinute = -1;
    /** Cooldowns: last lie / theft per person. */
    private final Map<Integer, Long> lastLieMinute = new HashMap<>();
    private final Map<Integer, Long> lastTheftMinute = new HashMap<>();

    public DarkDeeds() {}

    // ------------------------------------------------------------ hourly

    /** Once per sim-hour from {@link Sim#hourly()}. */
    public static void hourly(Sim sim) {
        DarkDeeds d = sim.darkDeeds;
        d.tryDiscoverLies(sim);
        d.trySteal(sim);
        d.tryFashionWeapon(sim);
        d.tryMurder(sim);
    }

    /** Once per sim-day from {@link Sim#daily()}: unsolved killings may surface. */
    public static void daily(Sim sim) {
        DarkDeeds d = sim.darkDeeds;
        if (d.unsolvedVictimId < 0) return;
        Person suspect = sim.getPerson(d.unsolvedSuspectId);
        Person victim = sim.getPerson(d.unsolvedVictimId);
        if (suspect == null || victim == null) { d.unsolvedVictimId = -1; return; }
        // Someone notices the weapon, the blood, the way the suspect
        // will not meet anyone's eye — about 3% a day, so most unsolved
        // killings surface within a month, and some never do.
        if (!sim.rng.chance(0.03)) return;
        d.unsolvedVictimId = -1;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1,
                "The camp has worked out what happened to " + victim.firstName + ". It was "
                + suspect.firstName + ". Nobody will say how they know. They just know.");
        applyMurderConsequences(sim, suspect, victim, false);
    }

    // ------------------------------------------------------------ lying

    /**
     * A person with something to hide tells a false story in
     * conversation. Called from {@code Agent.resolveSocialize()}.
     * The claim is logged as speech — the reader hears what was said,
     * not whether it was true. The truth comes out later, or not at all.
     */
    public static void maybeLie(Sim sim, Person teller, Person listener) {
        if (teller == null || listener == null) return;
        DarkDeeds d = sim.darkDeeds;
        long now = sim.elapsedMinutes;
        if (now - d.lastLieMinute.getOrDefault(teller.id, -100000L) < 7L * Sim.DAY_MINUTES) return;
        // Only people with something to hide lie: a recent theft, a
        // grudge they do not want named, or a conscience that is already
        // fraying (low trust, high denial).
        boolean hasSomethingToHide = d.theftsByPerson.getOrDefault(teller.id, 0) > 0
                || teller.mind.personality.denial > 60
                || teller.trustTo(listener.id) < 0;
        if (!hasSomethingToHide) return;
        if (!sim.rng.chance(0.10)) return;
        // What the lie is about: deny the stores, blame someone else,
        // or reassure falsely.
        Person about = null;
        double worstResentment = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == teller.id || q.id == listener.id) continue;
            double r = teller.mind.resentmentTo(q.id);
            if (r > worstResentment) { worstResentment = r; about = q; }
        }
        String claim;
        int aboutId;
        if (about != null && worstResentment > 20 && sim.rng.chance(0.5)) {
            aboutId = about.id;
            claim = "that it was " + about.firstName + " who took food from the stores";
        } else if (d.theftsByPerson.getOrDefault(teller.id, 0) > 0) {
            aboutId = teller.id;
            claim = "that " + Phrasing.subj(teller) + " had not touched the stores";
        } else {
            aboutId = teller.id;
            claim = "that everything is fine, that " + Phrasing.subj(teller) + " is not afraid at all";
        }
        d.lastLieMinute.put(teller.id, now);
        d.lies.add(new Lie(teller.id, listener.id, aboutId, claim, now));
        d.totalLies++;
        sim.log(now, EventLog.SOCIAL, teller.id,
                teller.firstName + " told " + listener.firstName + " " + claim + ".");
    }

    /** Hourly: a listener may work out that they were lied to. */
    private void tryDiscoverLies(Sim sim) {
        for (Lie lie : lies) {
            if (lie.discovered) continue;
            Person teller = sim.getPerson(lie.tellerId);
            Person listener = sim.getPerson(lie.listenerId);
            if (teller == null || listener == null || !teller.alive || !listener.alive) continue;
            // The less the listener trusts the teller, the sooner the
            // story falls apart — about 0.5%/hour at neutral trust, up
            // to ~1.5%/hour when trust has already broken down.
            double p = 0.005 + Math.max(0, -listener.trustTo(teller.id)) * 0.0001;
            if (!sim.rng.chance(p)) continue;
            lie.discovered = true;
            lie.discoveredMinute = sim.elapsedMinutes;
            totalLiesFoundOut++;
            listener.changeAffinity(teller.id, -10);
            listener.changeTrust(teller.id, -15);
            listener.mind.rememberEvent(teller.firstName + " lied to me — " + lie.claim + " — and I found out.",
                    Memory.BETRAYAL, 50, sim.elapsedMinutes, teller.id);
            InnerGrowth.addRegret(sim, teller, "lying to " + listener.firstName);
            teller.mind.stress = Mind.clamp(teller.mind.stress + 10);
            // v1.7.5 sleep coherence: the discovery still lands (the
            // memory, the trust hit, the trial below) but the line is
            // only written for someone up — a sleeper does not realise
            // a lie out loud. A daytime nap can put the listener to
            // sleep at any hour, so this cannot rely on the clock.
            if (listener.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, listener.id,
                        listener.firstName + " realised " + teller.firstName + " had lied — " + lie.claim
                        + " — and it was not true at all.");
            }
            // v1.6 customs: a lie that blamed someone else is an
            // accusation the camp can try — the listener calls the
            // teller to account for it in front of everyone.
            if (lie.aboutId >= 0 && lie.aboutId != teller.id) {
                Customs.maybeOpenTrial(sim, listener, teller, "lying", "strong");
            }
        }
    }

    // ------------------------------------------------------------ theft

    /** Hourly: a hungry person with little conscience may take food. */
    private void trySteal(Sim sim) {
        long now = sim.elapsedMinutes;
        if (sim.island.totalMeals(now) <= 0 && noPersonalStores(sim)) return;
        for (Person thief : new ArrayList<>(sim.alivePeople())) {
            if (Realism.young(thief)) continue;
            if (thief.body.hunger > 35) continue;
            if (now - lastTheftMinute.getOrDefault(thief.id, -100000L) < 3L * Sim.DAY_MINUTES) continue;
            // Conscience gates it: kind, loyal people almost never steal;
            // the desperate and the self-reliant sometimes do.
            double p = 0.008;
            if (thief.mind.agreeableness < 45) p += 0.008;
            if (thief.mind.personality.denial > 60) p += 0.006;
            if (thief.mind.personality.loyalty < 40) p += 0.006;
            if (!sim.rng.chance(p)) continue;
            lastTheftMinute.put(thief.id, now);
            totalThefts++;
            theftsByPerson.merge(thief.id, 1, Integer::sum);
            // A quarter of thefts target someone's personal store, when
            // one worth taking exists; the rest take from the communal
            // stores into the thief's own reserve.
            Person victim = pickStoreVictim(sim, thief);
            if (victim != null && sim.rng.chance(0.25)) {
                stealFromPersonalStore(sim, thief, victim);
            } else {
                stealFromCommunal(sim, thief);
            }
        }
    }

    private static boolean noPersonalStores(Sim sim) {
        for (Person p : sim.people) {
            if (p.alive && sim.planning.personalMeals(p) >= 1) return false;
        }
        return true;
    }

    private Person pickStoreVictim(Sim sim, Person thief) {
        Person best = null;
        double most = 1;
        for (Person p : sim.people) {
            if (!p.alive || p.id == thief.id || Realism.small(p)) continue;
            double have = sim.planning.personalMeals(p);
            if (have > most && thief.affinityTo(p.id) < 0) { most = have; best = p; }
        }
        return best;
    }

    private void stealFromCommunal(Sim sim, Person thief) {
        long now = sim.elapsedMinutes;
        FoodItem taken = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.isSpoiled(now) || f.meals <= 0) continue;
            if (f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            taken = f;
            break;
        }
        if (taken == null) return;
        taken.meals -= 1;
        if (taken.meals <= 0) sim.island.foodStores.remove(taken);
        sim.planning.addPersonalMeals(thief.id, 1);
        // Witnessed? Someone else at the same place, looking.
        Person witness = findWitness(sim, thief);
        if (witness != null) {
            witness.changeAffinity(thief.id, -12);
            witness.changeTrust(thief.id, -10);
            witness.mind.rememberEvent(thief.firstName + " took food from the stores when nobody was meant to be looking.",
                    Memory.BETRAYAL, 55, now, thief.id);
            FactionLife.noteTension(sim, witness, thief, "The others caught " + thief.firstName + " taking food from the stores.");
            sim.log(now, EventLog.SOCIAL, witness.id,
                    witness.firstName + " caught " + thief.firstName + " taking food from the stores, quietly, when " + Phrasing.subj(thief) + " thought nobody was looking.");
            // v1.6 customs: a witnessed theft is an accusation the camp
            // can try — the witness calls the thief to account.
            Customs.maybeOpenTrial(sim, witness, thief, "theft", "strong");
        } else {
            sim.log(now, EventLog.FOOD, -1,
                    "A meal has gone missing from the stores. Nobody saw who took it.");
        }
    }

    private void stealFromPersonalStore(Sim sim, Person thief, Person victim) {
        long now = sim.elapsedMinutes;
        double have = sim.planning.personalMeals(victim);
        if (have < 1) return;
        sim.planning.takePersonalMeals(victim.id, 1);
        sim.planning.addPersonalMeals(thief.id, 1);
        victim.mind.stress = Mind.clamp(victim.mind.stress + 5);
        victim.mind.fear = Mind.clamp(victim.mind.fear + 3);
        // v1.8.12 W6b sleep gate: a sleeping victim cannot discover
        // the theft — log the generic missing-meal line instead (same
        // as the unwitnessed branch above). Precedent: a sleeping
        // person cannot be a witness (same file, below).
        if (victim.activity == Types.Activity.SLEEP) {
            sim.log(now, EventLog.FOOD, -1,
                    "A meal has gone missing from the stores. Nobody saw who took it.");
        } else {
            sim.log(now, EventLog.SOCIAL, victim.id,
                    victim.firstName + " found their hidden store had been picked through. Some of the food they had set aside is gone, and they do not know who took it.");
        }
    }

    /** Someone else at the same place who happens to be looking (30%).
     *  v1.8.4: a sleeping person cannot be a witness — they are not
     *  looking. Without this, a theft witnessed in a sleeper's name
     *  writes waking SOCIAL lines for someone asleep (the dominant
     *  latent sleep-violation site; the jitter's RNG reshuffle put it
     *  on seed 20261127's covered 365d run). No awake witness means
     *  the theft goes unobserved, which trySteal already handles. */
    private Person findWitness(Sim sim, Person thief) {
        for (Person q : sim.people) {
            if (!q.alive || q.id == thief.id || Realism.small(q)) continue;
            if (q.activity == Types.Activity.SLEEP) continue;
            if (q.location == thief.location && sim.rng.chance(0.3)) return q;
        }
        return null;
    }

    // ------------------------------------------------------------ weapons

    /** True when this person carries something that can hurt: a club
     *  or a spear in usable condition. */
    public static boolean hasWeapon(Sim sim, Person p) {
        for (Tool t : sim.island.tools) {
            if (t.ownerId != p.id || t.condition <= 10) continue;
            if (t.type == Types.ToolType.CLUB || t.type == Types.ToolType.WOODEN_SPEAR) return true;
        }
        return false;
    }

    /** Plain line for the person page: what they carry. */
    public static String describeWeapon(Sim sim, Person p) {
        for (Tool t : sim.island.tools) {
            if (t.ownerId != p.id || t.condition <= 10) continue;
            if (t.type == Types.ToolType.CLUB) return "carries a heavy stick, sharpened at one end";
            if (t.type == Types.ToolType.WOODEN_SPEAR) return "carries a wooden spear";
        }
        return "";
    }

    /** Hourly: an angry, frightened or threatened person may take to
     *  carrying a heavy stick. */
    private void tryFashionWeapon(Sim sim) {
        for (Person p : new ArrayList<>(sim.alivePeople())) {
            if (Realism.young(p)) continue;
            if (hasWeapon(sim, p)) continue;
            boolean threatened = p.mind.personality.anger > 55
                    || p.mind.fear > 60
                    || strongestResentment(sim, p) > 50;
            if (!threatened) continue;
            if (sim.island.resource(Types.Resource.FIREWOOD) < 2 && sim.island.resource(Types.Resource.STONE) < 2) continue;
            if (!sim.rng.chance(0.02)) continue;
            // v1.7.3 sleep coherence: the chance roll above stays in
            // draw order; a sleeping person does not take up a weapon.
            if (p.activity == Types.Activity.SLEEP) continue;
            sim.island.tools.add(new Tool(Types.ToolType.CLUB, p.id, "a heavy stick, carried by " + p.firstName));
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id,
                    p.firstName + " has taken to carrying a heavy stick, sharpened at one end. They do not say why.");
        }
    }

    private static double strongestResentment(Sim sim, Person p) {
        double worst = 0;
        for (Person q : sim.people) {
            if (q.id != p.id) worst = Math.max(worst, p.mind.resentmentTo(q.id));
        }
        return worst;
    }

    // ------------------------------------------------------------ murder

    /** Hourly: the rarest, hardest-gated event in the sim. */
    /** v2.0 violence pass: hourly chance per standing grudge. Was 0.001,
     *  which fired within months of every 180-day cooldown. */
    static final double MURDER_HOURLY_CHANCE = 0.00005; // measured 3 in 240 colony-years at 0.000025; Pedro wants once or twice per colony

    private void tryMurder(Sim sim) {
        long now = sim.elapsedMinutes;
        if (now - lastMurderMinute < 180L * Sim.DAY_MINUTES) return;
        if (unsolvedVictimId >= 0) return; // one unsolved killing at a time
        for (Person attacker : new ArrayList<>(sim.alivePeople())) {
            if (Realism.young(attacker)) continue;
            // v2.0 violence pass (Pedro, 2026-12-09: "keep it but make it
            // rare"): only a grown adult ever kills. No new draw.
            if (!Development.isAdult(attacker)) continue;
            // v1.9.1 exemption (round5-exemption-spec §1a): exile removes
            // a person from the killing field in both directions — nobody
            // at the cliffs can murder, and nobody at the cliffs can be
            // murdered. The camp cast them out; it does not get to kill
            // them, and they do not get to kill in camp.
            if (attacker.exiled) continue;
            if (!hasWeapon(sim, attacker)) continue;
            for (Person victim : new ArrayList<>(sim.alivePeople())) {
                if (Realism.small(victim) || victim.id == attacker.id) continue;
                if (victim.pregnant) continue;
                // v2.0 violence pass: a child is never the victim.
                if (!Development.isAdult(victim)) continue;
                // Same exemption, victim side: flag-based, not
                // location-based — the exile sleeps at the beach
                // (Agent.setActivity) so a cliffs-only filter would
                // leave the observed beach murders possible.
                if (victim.exiled) continue;
                if (attacker.location != victim.location) continue;
                double resentment = attacker.mind.resentmentTo(victim.id);
                boolean grudge = resentment > 70;
                boolean rage = attacker.mind.personality.anger > 70
                        && attacker.affinityTo(victim.id) < -40
                        && attacker.mind.stress > 70;
                if (!grudge && !rage) continue;
                boolean victimWeak = victim.mind.willToLive < 40 || victim.body.overallHealth() < 60;
                if (!victimWeak && !grudge) continue;
                if (!sim.rng.chance(MURDER_HOURLY_CHANCE)) continue;
                commitMurder(sim, attacker, victim);
                return;
            }
        }
    }

    /** The killing itself: plain language, behaviour and state only. */
    private void commitMurder(Sim sim, Person attacker, Person victim) {
        long now = sim.elapsedMinutes;
        lastMurderMinute = now;
        totalMurders++;
        // Witnesses: others at the same place who happen to see it.
        List<Person> witnesses = new ArrayList<>();
        for (Person q : sim.people) {
            if (!q.alive || q.id == attacker.id || q.id == victim.id || Realism.small(q)) continue;
            if (q.location == victim.location && sim.rng.chance(0.5)) witnesses.add(q);
        }
        if (!witnesses.isEmpty()) {
            sim.die(victim, Types.DeathCause.INJURY,
                    "was killed by " + attacker.firstName + " in a moment nobody in camp will ever forget");
            sim.log(now, EventLog.SOCIAL, -1,
                    attacker.firstName + " struck " + victim.firstName + " down with the weapon they carried. "
                    + victim.firstName + " did not get up.");
            applyMurderConsequences(sim, attacker, victim, true);
            for (Person w : witnesses) {
                w.mind.rememberEvent("I saw " + attacker.firstName + " kill " + victim.firstName + ".",
                        Memory.FEAR, 90, now, attacker.id, victim.id);
                w.mind.personality.addMark(sim, w, "saw someone killed", 80);
            }
        } else {
            // Unwitnessed: the death note must not name the killer — the
            // camp does not know yet, and neither does the reader.
            unsolvedVictimId = victim.id;
            unsolvedSuspectId = attacker.id;
            unsolvedMinute = now;
            sim.die(victim, Types.DeathCause.INJURY,
                    "was found dead at " + placeName(victim.location) + ". Nobody saw what happened");
            attacker.mind.fear = Mind.clamp(attacker.mind.fear + 10);
            attacker.mind.stress = Mind.clamp(attacker.mind.stress + 15);
            InnerGrowth.addRegret(sim, attacker, "what happened to " + victim.firstName);
            lies.add(new Lie(attacker.id, -1, victim.id,
                    "that they had nothing to do with what happened to " + victim.firstName, now));
            totalLies++;
        }
    }

    /** What follows a killing once it is known: the killer is done here. */
    private static void applyMurderConsequences(Sim sim, Person attacker, Person victim, boolean witnessed) {
        long now = sim.elapsedMinutes;
        attacker.mind.grief = Mind.clamp(attacker.mind.grief + 40);
        attacker.mind.willToLive = Mind.clamp(attacker.mind.willToLive - 20);
        attacker.mind.stress = Mind.clamp(attacker.mind.stress + 30);
        attacker.mind.fear = Mind.clamp(attacker.mind.fear + 20);
        attacker.mind.personality.addMark(sim, attacker, "killed someone", 90);
        InnerGrowth.addRegret(sim, attacker, "what happened to " + victim.firstName);
        for (Person q : sim.people) {
            if (!q.alive || q.id == attacker.id) continue;
            q.changeAffinity(attacker.id, -30);
            q.changeTrust(attacker.id, -40);
            q.mind.rememberEvent(attacker.firstName + " killed " + victim.firstName + ".",
                    Memory.BETRAYAL, 85, now, attacker.id, victim.id);
        }
        Faction f = Faction.of(sim, attacker);
        if (f != null) {
            f.memberIds.remove(Integer.valueOf(attacker.id));
            sim.log(now, EventLog.FACTION, attacker.id,
                    attacker.firstName + " has been driven out of " + f.name + ". Nobody will share a fire with them now.");
            if (f.memberIds.size() < 3) {
                f.active = false;
                sim.log(now, EventLog.FACTION, -1, f.name + " has fallen apart.");
            }
        }
        // v1.6 customs: a known killing ends in exile — the killer is
        // cast out of the camp itself, not just out of their faction,
        // and never comes back.
        Customs.exile(sim, attacker, "murder");
    }

    /** How many thefts this person has committed (for trial verdicts:
     *  a repeat thief is punished, not just asked to apologise). */
    public int theftsBy(int personId) {
        return theftsByPerson.getOrDefault(personId, 0);
    }

    /**
     * v1.6 customs: taking another person's tool without asking is
     * theft, and it is treated as theft — the victim loses trust and
     * affinity, remembers it as a betrayal, and the camp's bad blood
     * is named. The thief keeps the tool (that is the point of the
     * theft); a trial can make them hand it back.
     */
    public static void noteOwnershipTheft(Sim sim, Person thief, Person victim, String itemDesc) {
        if (thief == null || victim == null) return;
        DarkDeeds d = sim.darkDeeds;
        long now = sim.elapsedMinutes;
        d.totalThefts++;
        d.theftsByPerson.merge(thief.id, 1, Integer::sum);
        d.lastTheftMinute.put(thief.id, now);
        victim.changeAffinity(thief.id, -12);
        victim.changeTrust(thief.id, -10);
        thief.changeAffinity(victim.id, -4);
        victim.mind.rememberEvent(thief.firstName + " took my " + itemDesc + " without asking.",
                Memory.BETRAYAL, 55, now, thief.id);
        FactionLife.noteTension(sim, victim, thief,
                "They caught " + thief.firstName + " taking " + victim.firstName + "'s " + itemDesc + ".");
        // v1.8.8: the victim must be awake to have caught anyone —
        // a sleeping victim cannot find a thief. The theft itself
        // (trust, affinity, memory, faction tension) lands above
        // regardless; only the line waits.
        if (victim.activity != Types.Activity.SLEEP) {
            sim.log(now, EventLog.SOCIAL, victim.id,
                    victim.firstName + " found " + thief.firstName + " with their " + itemDesc
                    + " — taken without asking, and " + thief.firstName + " did not deny it.");
        }
    }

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

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> ls = new ArrayList<>();
        for (Lie lie : lies) ls.add(lie.toJson());
        m.put("lies", ls);
        Map<String, Object> th = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : theftsByPerson.entrySet()) th.put(String.valueOf(e.getKey()), e.getValue());
        m.put("theftsByPerson", th);
        m.put("totalLies", totalLies);
        m.put("totalLiesFoundOut", totalLiesFoundOut);
        m.put("totalThefts", totalThefts);
        m.put("totalMurders", totalMurders);
        m.put("lastMurderMinute", lastMurderMinute);
        // v1.9 G3 (save/load identity): the lie/theft cooldowns must
        // survive a save, or a reload re-evaluates a recent liar/thief
        // and spends a world-RNG draw the fresh run does not — the two
        // worlds diverge the next hour (found by ProbeV19War's save/load
        // check, seed 20261127 day 31 17:00: one extra trySteal draw).
        Map<String, Object> ll = new HashMap<>();
        for (Map.Entry<Integer, Long> e : lastLieMinute.entrySet()) ll.put(String.valueOf(e.getKey()), e.getValue());
        m.put("lastLieMinute", ll);
        Map<String, Object> lt = new HashMap<>();
        for (Map.Entry<Integer, Long> e : lastTheftMinute.entrySet()) lt.put(String.valueOf(e.getKey()), e.getValue());
        m.put("lastTheftMinute", lt);
        m.put("unsolvedVictimId", unsolvedVictimId);
        m.put("unsolvedSuspectId", unsolvedSuspectId);
        m.put("unsolvedMinute", unsolvedMinute);
        return m;
    }

    @SuppressWarnings("unchecked")
    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // v1.4.0 save: no dark deeds yet
        lies.clear();
        for (Object o : Json.list(m, "lies")) {
            if (o instanceof Map) lies.add(Lie.fromJson((Map<String, Object>) o));
        }
        theftsByPerson.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "theftsByPerson").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    theftsByPerson.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        totalLies = Json.integer(m, "totalLies", 0);
        totalLiesFoundOut = Json.integer(m, "totalLiesFoundOut", 0);
        totalThefts = Json.integer(m, "totalThefts", 0);
        totalMurders = Json.integer(m, "totalMurders", 0);
        lastMurderMinute = Json.lng(m, "lastMurderMinute", -1000000);
        // v1.9 G3: absent in older saves — a missing key means no
        // cooldown owed, exactly as before the keys existed.
        lastLieMinute.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "lastLieMinute").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    lastLieMinute.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        lastTheftMinute.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "lastTheftMinute").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    lastTheftMinute.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        unsolvedVictimId = Json.integer(m, "unsolvedVictimId", -1);
        unsolvedSuspectId = Json.integer(m, "unsolvedSuspectId", -1);
        unsolvedMinute = Json.lng(m, "unsolvedMinute", -1);
    }
}

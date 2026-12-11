package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v2.0 "bigger island": the out-camp.
 *
 * A colony that has outgrown one beach starts to use the far side of the
 * island. A few fit adults walk out to the richest far ground the camp
 * knows -- the lake, the north reef, the far beach, the valley -- and stay
 * there for days or weeks, fishing and smoking what they catch, then carry
 * it home. After enough time spent there somebody builds a hut and the
 * place becomes a second, smaller camp that is rarely empty.
 *
 * Life at the out-camp is simulated in outline, the way a voyage is:
 * people there work by day and sleep by night, eat and drink from the
 * ground they are living on, and their bodies (illness, wounds, healing)
 * run exactly as at camp. They are "away" to every camp system.
 */
public final class Outpost {
    /** Where the out-camp is; null until the first party walks out. */
    public Types.Place place;
    public long foundedMinute = -1;
    public boolean hut;
    public double personDays;
    public int stays;
    /** Meals smoked and waiting to be carried home. */
    public double haul;

    public static boolean living(Person p) { return p.outSince >= 0; }

    private static boolean ENABLED = true;
    /** True while the out-camp writes its own lines, so the log does not hide them as "about someone away". */
    static boolean speaking = false;

    // ---- daily -------------------------------------------------------

    static void daily(Sim sim) {
        if (!ENABLED) return;
        Outpost o = sim.outpost;
        long now = sim.elapsedMinutes;
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) if (p.alive && !p.departed && living(p)) out.add(p);
        if (!out.isEmpty()) {
            o.keep(sim, out, now);
            return;
        }
        if (sim.dayNumber() < 240 || sim.island.storm) return;
        int camp = 0, adults = 0;
        for (Person p : sim.people) {
            if (!atCamp(sim, p) || p.ageYears < 1) continue;
            camp++;
            if (Development.isAdult(p)) adults++;
        }
        if (camp < 14 || adults < 8) return;
        // Nobody walks away from a hungry camp.
        if (sim.island.totalMeals(now) < camp * 0.5) return;
        Types.Place site = o.place != null ? o.place : chooseSite(sim);
        if (site == null) return;
        if (!sim.rng.chance(o.place == null ? 1 / 25.0 : o.hut ? 1 / 8.0 : 1 / 18.0)) return;
        List<Person> party = pickParty(sim, Math.min(o.hut ? 4 : 3, adults / 4));
        if (party.size() < 2) return;
        o.setOut(sim, party, site, now);
    }

    private static boolean atCamp(Sim sim, Person p) {
        return p.alive && !p.departed && !p.exiled && !living(p) && !Escape.isAway(sim, p.id);
    }

    /** The richest far ground the camp knows, with water to live on. */
    private static Types.Place chooseSite(Sim sim) {
        Types.Place[] order = {Types.Place.LAKE, Types.Place.NORTH_REEF, Types.Place.FAR_BEACH, Types.Place.VALLEY};
        for (Types.Place p : order) if (sim.island.isDiscovered(p)) return p;
        return null;
    }

    private static boolean fitToGo(Sim sim, Person p) {
        if (!atCamp(sim, p) || !Development.isAdult(p) || p.ageYears > 58) return false;
        if (p.pregnant || p.body.overallHealth() < 70 || Realism.tooSickToWork(p) || Realism.badHand(p)) return false;
        if (p.mind.willToLive < 45 || p.mind.grief > 60) return false;
        if (p.activity == Types.Activity.SLEEP || p.activity == Types.Activity.GIVE_BIRTH) return false;
        // Parents of small children stay with them.
        for (Person q : sim.people) {
            if (q.alive && !q.departed && q.ageYears < 10 && (q.motherId == p.id || q.fatherId == p.id)) return false;
        }
        return true;
    }

    private static double craft(Person p) {
        return Math.max(p.skill(Types.Skill.FISHING), p.skill(Types.Skill.FORAGING));
    }

    private static List<Person> pickParty(Sim sim, int size) {
        List<Person> ok = new ArrayList<>();
        for (Person p : sim.people) if (fitToGo(sim, p)) ok.add(p);
        List<Person> party = new ArrayList<>();
        if (ok.size() < 2 || size < 2) return party;
        Person lead = null;
        for (Person p : ok) if (lead == null || craft(p) > craft(lead)) lead = p;
        party.add(lead);
        // Their partner goes if they can; after that, whoever gets on with them best.
        for (Person p : ok) if (p.id == lead.partnerId) party.add(p);
        while (party.size() < size) {
            Person best = null;
            for (Person p : ok) {
                if (party.contains(p)) continue;
                // Nobody goes without their own partner if that partner is staying behind unfit.
                if (best == null || p.affinityTo(lead.id) > best.affinityTo(lead.id)) best = p;
            }
            if (best == null || (best.affinityTo(lead.id) < 5 && party.size() >= 2)) break;
            party.add(best);
        }
        return party;
    }

    private static String names(List<Person> ps) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ps.size(); i++) {
            if (i > 0) sb.append(i == ps.size() - 1 ? " and " : ", ");
            sb.append(ps.get(i).firstName);
        }
        return sb.toString();
    }

    static String siteName(Types.Place p) {
        switch (p) {
            case LAKE: return "the lake";
            case NORTH_REEF: return "the north reef";
            case FAR_BEACH: return "the far beach";
            case VALLEY: return "the valley";
            default: return "the " + p.name().toLowerCase().replace('_', ' ');
        }
    }

    private static String catchWord(Types.Place p) {
        return p == Types.Place.VALLEY ? "dried fruit" : "smoked fish";
    }

    private void setOut(Sim sim, List<Person> party, Types.Place site, long now) {
        boolean first = place == null;
        place = site;
        if (first) foundedMinute = now;
        String who = names(party);
        if (first) {
            sim.log(now, EventLog.MILESTONE, -1, who + " packed what they could carry and walked out to "
                    + siteName(site) + ". The beach cannot feed everyone any more, and they mean to stay out there "
                    + "a while and bring back what they catch.");
            for (Person q : sim.people) {
                if (q.alive && q.ageYears >= 6) q.mind.remember("The day the first of us went to live out at " + siteName(site) + ".");
            }
        } else {
            sim.log(now, EventLog.SOCIAL, -1, Phrasing.pickLog(sim,
                    who + " have gone out to " + siteName(site) + (hut ? ", to the hut there." : " for a spell."),
                    who + " left for " + siteName(site) + " this morning with lines and baskets.",
                    who + " walked out to " + siteName(site) + ". They will be gone some days."));
        }
        int days = 6 + sim.rng.nextInt(hut ? 24 : 9);
        for (Person p : party) {
            p.outSince = now;
            p.outUntil = now + days * (long) Sim.DAY_MINUTES;
            Types.Place was = p.location;
            p.location = site;
            p.lastPlace = site;
            p.walkDebt = 0;
            p.walkFrom = was;
            p.walkingUntil = now + Math.min(360, Geography.walkMinutes(was, site));
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 0;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = "is walking out to " + siteName(site) + ".";
        }
    }

    /** One day for the people living out there. */
    private void keep(Sim sim, List<Person> out, long now) {
        boolean home = false;
        String why = null;
        for (Person p : out) {
            personDays++;
            haul = Math.min(12.0 * out.size(), haul + 0.3 + craft(p) * 0.008);
            if (now >= p.outUntil) home = true;
            if (p.body.overallHealth() < 55 || Realism.tooSickToWork(p)) { home = true; why = p.firstName + " was not well"; }
            if (p.pregnant && Agent.isThirdTrimester(p)) { home = true; why = p.firstName + "'s time is getting near"; }
        }
        if (sim.island.storm && !hut) { home = true; why = "the weather turned"; }
        if (!hut && personDays >= 150) {
            hut = true;
            sim.log(now, EventLog.MILESTONE, -1, "There is a hut at " + siteName(place) + " now: a roof, a smoking rack "
                    + "and a ring of stones for the fire. " + names(out) + " built it. The island has a second camp.");
        } else if (!home && sim.rng.chance(0.12)) {
            Person p = out.get(sim.rng.nextInt(out.size()));
            sim.log(now, EventLog.DAILY, p.id, Phrasing.pickLog(sim,
                    "Smoke over " + siteName(place) + " this evening. " + names(out) + " are still out there.",
                    p.firstName + " has the racks full at " + siteName(place) + ".",
                    "A good day's catch at " + siteName(place) + ", by the look of the smoke.",
                    p.firstName + " mended the lines at " + siteName(place) + " and set them again before dark."));
        }
        if (home) { comeHome(sim, out, now, why); return; }
        // Days and nights with nobody else for miles: people grow closer, or find out they cannot.
        for (Person a : out) for (Person b : out) if (a != b) a.changeAffinity(b.id, a.affinityTo(b.id) < -10 ? -0.2 : 0.3);
        speaking = true;
        try {
            if (out.size() >= 2 && sim.rng.chance(0.30)) byTheFire(sim, out, now);
            if (sim.rng.chance(0.02)) lookAround(sim, out, now);
        } finally { speaking = false; }
    }

    /** Something said at the out-camp fire, drawn from how the stay is actually going. */
    private void byTheFire(Sim sim, List<Person> out, long now) {
        Person a = out.get(sim.rng.nextInt(out.size()));
        Person b = a;
        while (b == a) b = out.get(sim.rng.nextInt(out.size()));
        int n = out.size();
        long daysLeft = Math.max(1, (a.outUntil - now) / Sim.DAY_MINUTES);
        long daysOut = (now - a.outSince) / Sim.DAY_MINUTES;
        String at = siteName(place);
        List<String[]> can = new ArrayList<>();
        Person missed = null;
        Person partner = a.partnerId >= 0 ? sim.getPerson(a.partnerId) : null;
        if (partner != null && partner.alive && !partner.departed && !out.contains(partner)) missed = partner;
        if (missed == null) {
            for (Person q : sim.people) {
                if (q.alive && !q.departed && !out.contains(q) && (q.motherId == a.id || q.fatherId == a.id)) { missed = q; break; }
            }
        }
        if (missed != null && daysOut >= 2) {
            can.add(new String[]{"I keep wondering how " + missed.firstName + " is getting on back at the beach.",
                    daysLeft <= 1 ? "You can ask tomorrow. We are nearly done here."
                            : "A few more days and you can ask " + Phrasing.obj(missed) + " yourself."});
        }
        if (haul >= 9.0 * n) {
            can.add(new String[]{"The racks are nearly full. We could not carry much more than this.",
                    "Then we start back as soon as the weather holds."});
        } else if (daysOut >= 4 && haul < 1.5 * n) {
            can.add(new String[]{"Days out here and hardly anything to show for it.",
                    "The fish are there. They are just not biting for us."});
        }
        if (!hut && sim.island.rainMmPerHour > 0.5) {
            can.add(new String[]{"If we are going to keep coming out to " + at + " we need a roof.",
                    "Next time we stay long enough to build one."});
        }
        if (!hut && personDays >= 90) {
            can.add(new String[]{"A few more stays and there will be a proper hut here.",
                    "I have already picked the spot. Up off the wet ground."});
        }
        if (hut && daysOut >= 3) {
            can.add(new String[]{"It is quiet out here. I did not know how loud the camp was until I left it.",
                    "Give it a week. You will miss the noise."});
        }
        double warmth = a.affinityTo(b.id);
        if (warmth >= 40 && daysOut >= 2) {
            can.add(new String[]{"I am glad it was you who came out here with me.", "So am I."});
        } else if (warmth < -5) {
            can.add(new String[]{"You have barely said a word since we left the beach.",
                    "I came out here to fish, not to talk."});
        }
        if (sim.isNight() || sim.hourOfDay() >= 18) {
            can.add(new String[]{"You can see the whole sky from here.", "I had forgotten there were that many."});
        }
        if (stays >= 3) {
            can.add(new String[]{"I know this water better than the cove now.", "It knows us too. The easy fish are gone."});
        }
        java.util.Collections.shuffle(can, new java.util.Random(sim.rng.nextInt(1 << 30)));
        for (String[] lines : can) {
            if (Phrasing.usedWithin(sim, lines[0], 40L * Sim.DAY_MINUTES)) continue;
            Phrasing.markUsed(sim, lines[0]);
            List<String> said = new ArrayList<>();
            said.add(Self.speak(a, lines[0]));
            said.add(Self.speak(b, lines[1]));
            sim.dialogues.add(new Dialogue(now, a.id, b.id, said));
            while (sim.dialogues.size() > Aliveness.MAX_DIALOGUES) sim.dialogues.remove(0);
            sim.log(now, EventLog.DIALOGUE, a.id, a.firstName + ": \"" + said.get(0) + "\" " + b.firstName + ": \"" + said.get(1) + "\"");
            double d = warmth < -5 ? -0.5 : 0.5;
            a.changeAffinity(b.id, d);
            b.changeAffinity(a.id, d);
            return;
        }
    }

    /** Living on the far side, people find what the camp never walked far enough to see. */
    private void lookAround(Sim sim, List<Person> out, long now) {
        Types.Place found = null;
        int best = 150;
        for (Types.Place q : Types.Place.values()) {
            if (sim.island.isDiscovered(q) || !Geography.reachable(sim, q)) continue;
            int w = Geography.walkMinutes(place, q);
            if (w < best) { best = w; found = q; }
        }
        if (found == null) return;
        Person p = out.get(sim.rng.nextInt(out.size()));
        sim.island.discovered[found.ordinal()] = true;
        sim.island.discoveredMinute[found.ordinal()] = now;
        sim.log(now, EventLog.DISCOVERY, p.id, p.firstName + " found " + Agent.describePlace(found)
                + ", walking out from the out-camp at " + siteName(place) + ".");
        for (Person q : sim.people) {
            if (q.alive) q.mind.remember("The day " + p.firstName + " found " + Agent.describePlace(found) + ".");
        }
    }

    private void comeHome(Sim sim, List<Person> out, long now, String why) {
        Types.Place site = place;
        int meals = (int) Math.floor(haul);
        for (Person p : out) {
            p.outSince = -1;
            p.outUntil = -1;
            p.location = Types.Place.BEACH;
            p.lastPlace = Types.Place.BEACH;
            p.walkFrom = site;
            p.walkDebt = Math.min(360, Geography.walkMinutes(site, Types.Place.BEACH));
            p.activity = Types.Activity.IDLE;
            p.activityMinutesLeft = 0;
            p.activityElapsed = 0;
            p.activityDetail = "";
            p.mind.hope = Mind.clamp(p.mind.hope + 2);
        }
        stays++;
        haul = 0;
        if (meals > 0) {
            FoodItem f = new FoodItem(site == Types.Place.VALLEY ? Types.FoodKind.FRUIT : Types.FoodKind.FISH_COOKED,
                    meals, now + 15L * Sim.DAY_MINUTES);
            f.smoked = site != Types.Place.VALLEY;
            f.source = "out-camp";
            sim.island.foodStores.add(f);
        }
        String who = names(out);
        String verb = out.size() == 1 ? " is" : " are";
        String load = meals > 0 ? " with " + meals + " meals of " + catchWord(site) + " on their backs" : " with empty baskets";
        sim.log(now, EventLog.FOOD, -1, why != null
                ? who + verb + " on the way back from " + siteName(site) + load + " -- " + why + "."
                : who + verb + " on the way back from " + siteName(site) + load + ".");
    }

    // ---- per minute --------------------------------------------------

    private static double toward(double v, double target, double rate) {
        return Body.clamp(v + (target - v) * rate, 0, 100);
    }

    /** One minute for someone living at the out-camp. */
    static void tick(Sim sim, Person p) {
        Outpost o = sim.outpost;
        Body b = p.body;
        boolean night = sim.isNight();
        boolean walking = sim.elapsedMinutes < p.walkingUntil;
        boolean roof = o.hut;
        b.hunger = toward(b.hunger, 72, 0.003);
        b.thirst = toward(b.thirst, 78, 0.006);
        if (night && !walking) b.sleep = Body.clamp(b.sleep + 0.30 * Pain.sleepFactor(p), 0, 100);
        else b.sleep = Body.clamp(b.sleep - 0.055, 0, 100);
        b.energy = toward(b.energy, night ? 80 : 55, 0.004);
        double warm = 68 - (night ? 12 : 0) + Clothing.warmthBonus(p) + (roof && night ? 8 : 0);
        if (sim.island.rainMmPerHour > 0.5 && !roof) warm -= 15 * (1 - Clothing.rainProtection(p) / 100.0);
        b.warmth = toward(b.warmth, warm, 0.004);
        b.shelter = toward(b.shelter, roof ? 70 : 45, 0.002);
        b.safety = toward(b.safety, 60, 0.002);
        b.social = toward(b.social, 60, 0.002);
        b.comfort = toward(b.comfort, roof ? 55 : 45, 0.002);
        b.hygiene = toward(b.hygiene, 60, 0.002);
        // What they are doing, for anyone looking.
        if (p.activityMinutesLeft > 0) { p.activityMinutesLeft--; p.activityElapsed++; return; }
        int h = sim.hourOfDay();
        String at = siteName(o.place == null ? p.location : o.place);
        Types.Activity a;
        String d;
        if (walking) { a = Types.Activity.REST; d = "is walking out to " + at + "."; }
        else if (night) { a = Types.Activity.SLEEP; d = roof ? "is asleep in the hut at " + at + "." : "is asleep by a small fire at " + at + "."; }
        else if (h < 11) { a = Types.Activity.FISH; d = o.place == Types.Place.VALLEY ? "is picking fruit in the valley." : "is fishing at " + at + "."; }
        else if (h < 14) { a = Types.Activity.REST; d = "is tending the smoking rack at " + at + "."; }
        else if (h < 18) { a = Types.Activity.FISH; d = o.place == Types.Place.VALLEY ? "is picking fruit in the valley." : "is working the lines at " + at + "."; }
        else { a = Types.Activity.REST; d = "sits by the out-camp fire at " + at + "."; }
        p.activity = a;
        p.activityDetail = d;
        p.activityMinutesLeft = 60;
        p.activityElapsed = 0;
        p.activityTargetId = -1;
    }

    // ---- save --------------------------------------------------------

    Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("place", place == null ? "" : place.name());
        m.put("foundedMinute", foundedMinute);
        m.put("hut", hut);
        m.put("personDays", personDays);
        m.put("stays", stays);
        m.put("haul", haul);
        return m;
    }

    void fromJson(Map<String, Object> m) {
        if (m == null) return;
        String s = Json.str(m, "place", "");
        try { place = s.isEmpty() ? null : Types.Place.valueOf(s); } catch (IllegalArgumentException e) { place = null; }
        foundedMinute = Json.lng(m, "foundedMinute", -1);
        hut = Json.bool(m, "hut", false);
        personDays = Json.num(m, "personDays", 0);
        stays = Json.integer(m, "stays", 0);
        haul = Json.num(m, "haul", 0);
    }
}

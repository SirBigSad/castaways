package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 2 — Last founder dies / a new people: what happens when
 * the ten who woke on the beach stop being the camp and the
 * island-born become the people.
 *
 * <ul>
 *   <li>Founders alive are tracked, not assumed: the original ten are
 *       the people {@link Myth#isFounder} recognises (ids 0-9, no
 *       island parents). A founder who sailed away counts as gone
 *       from the island too (alive is false for the departed), but
 *       only a founder with a death cause is an ancestor in the myth
 *       — the departed have no death, and the living do not know if
 *       they are alive or dead (see {@link Myth}).</li>
 *   <li>One founder left: "the last founder" — a milestone log line
 *       telling the full story of the death that left them alone
 *       (who died, how, on what day, who is left), and a thought
 *       from one awake survivor. Fires once, for whoever the last
 *       founder is.</li>
 *   <li>No founders left: "the founders are gone" — a founding-myth
 *       event: the dead founders are named as ancestors, the colony
 *       gives itself a name (generated once, from island-word parts,
 *       recorded), and the island-born are named as the new people.
 *       The naming gives each living adult +1 hope, once — the only
 *       stat effect in the group, and a small one.</li>
 *   <li>Second-generation identity: children born on the island are
 *       "island-born" (motherId != -1). When one reaches adulthood
 *       ({@link Development#isAdult}) that is a coming-of-age marker:
 *       recorded once per person, logged with the full story of the
 *       day, +1 hope for the young adult, once. Nothing here touches
 *       fertility or birth mechanics — births are observed, never
 *       changed.</li>
 *   <li>After the founders are gone, an island-born adult very
 *       occasionally (at most one reflection a week, 5% a day) says
 *       something about the founders in a log line — the myth staying
 *       alive in ordinary talk.</li>
 *   <li>Mostly observational, no new death paths, no free resources,
 *       no new food. All chance rolls AND all phrasing variant picks
 *       flow through {@code sim.newPeopleRng}, a dedicated stream
 *       seeded from the world seed, so the group never re-rolls the
 *       world's luck. The phrasing picks deliberately do NOT use the
 *       shared {@code aliveRng} stream, against the usual convention:
 *       {@code aliveRng} is not purely display in this codebase — its
 *       draws gate dialogue, and dialogue moves mutual affinity by
 *       &plusmn;0.5 and plants kindness memories
 *       ({@link Aliveness#applyDialogueEffects}), which feed back into
 *       Agent decisions and survival. The shared used-line sets are
 *       still honoured ({@link Phrasing#pick} scans them), so the
 *       7-day no-repeat rule still holds; only the random start comes
 *       from the group's stream. State lives on {@link Sim#newPeople}
 *       and persists in JSON with
 *       tolerant defaults — a v1.8.13 save loads with ten founders
 *       (or however many are still alive in it) and starts recording
 *       from the day it is loaded.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} (hook line marked
 * {@code // v1.9 new people:}). Attributed MILESTONE lines are not a
 * waking category, so they never trip the sleep counter; the one
 * MIND line (a reflection) is only ever written for someone awake,
 * and thoughts are only ever added to someone awake.
 */
public final class NewPeople {

    /** First halves of generated colony names. */
    static final String[] NAME_FIRST = {
        "Salt", "Shell", "Coral", "Palm", "Tide", "Sand", "Stone", "Wind",
        "Gull", "Reef", "Fern", "Star", "Drift", "Ember",
    };
    /** Second halves of generated colony names. */
    static final String[] NAME_SECOND = {
        "shore", "landing", "town", "hold", "bay", "rock", "field", "home",
        "watch", "light", "ford", "mark",
    };
    /** Chance per day of a post-founders reflection line (at most one a week). */
    static final double REFLECTION_CHANCE = 0.05;

    // ------------------------------------------------------------ state
    /** Founders still alive on the island, as of the last daily tick. */
    public int foundersAlive = 10;
    /** Id of the last founder, once only one is left (-1 while more remain). */
    public int lastFounderId = -1;
    /** Minute the last-founder state was first noted (-1 while more remain). */
    public long lastFounderMinute = -1;
    /** True once no founder is left alive on the island. */
    public boolean foundersGone = false;
    /** Minute the founders-gone event fired (-1 while a founder lives). */
    public long foundersGoneMinute = -1;
    /** The colony's own name, once it has given itself one (""). */
    public String colonyName = "";
    /** Minute the colony was named (-1 while unnamed). */
    public long colonyNameMinute = -1;
    /** Id of the person who gave the colony its name (-1 while unnamed). */
    public int colonyNameGiverId = -1;
    /** Dead founders named as ancestors when the founders went (first names). */
    public final List<String> ancestors = new ArrayList<>();
    /** Founders who sailed away, fate unknown, when the founders went (first names). */
    public final List<String> departedFounders = new ArrayList<>();
    /** Island-born people who have come of age, by id (insertion order). */
    public final List<Integer> comingOfAgeIds = new ArrayList<>();
    /** Minute each island-born person came of age, by id. */
    public final Map<Integer, Long> comingOfAgeMinutes = new LinkedHashMap<>();
    /** Last reflection minute; -100000 so the first one is never
     *  blocked by the weekly cooldown. */
    public long lastReflectionMinute = -100000;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int lastFounderEvents;
    public int foundersGoneEvents;
    public int namingEvents;
    public int comingOfAgeEvents;
    public int reflectionEvents;

    // ------------------------------------------------------------ accessors

    /** Founders still alive on the island, in id order. */
    public static List<Person> livingFounders(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (Myth.isFounder(p) && p.alive) out.add(p);
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    /** True for someone born on the island (a founder's child, or a later generation). */
    public static boolean isIslandBorn(Person p) {
        return p != null && p.motherId != -1;
    }

    /** Island-born people alive now, in id order. */
    public static List<Person> livingIslandBorn(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (isIslandBorn(p) && p.alive) out.add(p);
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    /** Island-born adults alive now, in id order. */
    public static List<Person> livingIslandBornAdults(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (isIslandBorn(p) && p.alive && Development.isAdult(p)) out.add(p);
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    /** The most recently dead founder (by death minute), or null. */
    public static Person latestDeadFounder(Sim sim) {
        Person best = null;
        for (Person p : sim.people) {
            if (!Myth.isFounder(p) || p.alive || p.deathCause == null) continue;
            if (best == null || p.deathMinute > best.deathMinute) best = p;
        }
        return best;
    }

    /** Day number (1-based) of a sim minute. */
    public static long dayOf(long minute) {
        return minute / Sim.DAY_MINUTES + 1;
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day (daytime content). */
    public void tickDaily(Sim sim) {
        List<Person> alive = livingFounders(sim);
        foundersAlive = alive.size();
        if (alive.size() == 1 && lastFounderId != alive.get(0).id) {
            noteLastFounder(sim, alive.get(0));
        }
        if (alive.isEmpty() && !foundersGone) {
            foundersGoneEvent(sim);
        }
        if (foundersGone && colonyName.isEmpty() && sim.aliveCount() > 0) {
            nameColony(sim);
        }
        maybeComingOfAge(sim);
        maybeReflection(sim);
    }

    // ------------------------------------------------------------ last founder

    /** Staged entry (also used by the probe): note that this founder is the last one left. */
    public void noteLastFounder(Sim sim, Person last) {
        if (last == null) return;
        lastFounderId = last.id;
        lastFounderMinute = sim.elapsedMinutes;
        lastFounderEvents++;
        Person dead = latestDeadFounder(sim);
        String deadPart;
        if (dead == null) {
            deadPart = "The others are gone — sailed away or lost, one by one — and now only "
                    + last.firstName + " of the ten who woke on the beach is left.";
        } else {
            String note = dead.deathNote == null || dead.deathNote.isEmpty()
                    ? "died" : dead.deathNote;
            deadPart = dead.firstName + " " + note + " on day " + dayOf(dead.deathMinute)
                    + ", and now only " + last.firstName
                    + " of the ten who woke on the beach is left alive.";
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, last.id, Phrasing.pickLog(sim, sim.newPeopleRng,
                deadPart + " " + Phrasing.subjCap(last) + " is the last founder.",
                deadPart + " The camp looked round the fire that night and counted, and the count came to one: " + last.firstName + ", the last founder.",
                deadPart + " " + last.firstName + " carries the whole beginning now, alone — the last founder.",
                deadPart + " Nobody said it out loud at first. Then somebody did: " + last.firstName + " is the last founder.",
                deadPart + " The ten who woke on the beach are down to " + last.firstName + ", the last founder, and everyone on the island knows it.",
                deadPart + " " + last.firstName + " is the last founder left, and the island-born watch " + Phrasing.obj(last) + " the way you watch the last page of a story."));
        // One thought from the colony: a single awake adult survivor
        // (prefer a child of the last founder, else the oldest awake
        // adult) thinks it in the first person. One thought, not one
        // per person — the same first-person sentence thought by nine
        // people at once would be a repeat.
        Person thinker = thoughtThinker(sim, last);
        if (thinker != null) {
            String thought = Phrasing.pickLogOrNull(sim, sim.newPeopleRng,
                    "If " + last.firstName + " goes too, there will be nobody left who remembers the boat. It will all be stories then.",
                    "I keep looking at " + last.firstName + " and thinking: " + Phrasing.subj(last) + " is the last one who was there at the start.",
                    "There were ten of them once. Now there is " + last.firstName + ", and the rest of us were born here.",
                    "When " + last.firstName + " is gone, the beginning goes with " + Phrasing.obj(last) + ". I am not ready for that.",
                    "I never thought I would live to see the founders down to one. " + last.firstName + " is still here, though. Still here.",
                    last.firstName + " is the last founder. I find myself listening harder whenever " + Phrasing.subj(last) + " talks about the first days.");
            if (thought != null) {
                thinker.mind.thoughts.add(new Thought(sim.elapsedMinutes, thinker.id, "grief", thought, 0));
            }
        }
    }

    /** One awake adult survivor to carry the last-founder thought. */
    private Person thoughtThinker(Sim sim, Person last) {
        Person oldest = null;
        for (Person p : sim.people) {
            if (!p.alive || p.id == last.id || p.activity == Types.Activity.SLEEP) continue;
            if (!Development.isAdult(p)) continue;
            if (p.motherId == last.id || p.fatherId == last.id) return p;
            if (oldest == null || p.ageYears > oldest.ageYears) oldest = p;
        }
        return oldest;
    }

    // ------------------------------------------------------------ founders gone

    /** Staged entry (also used by the probe): the founders are gone — the founding-myth event. */
    public void foundersGoneEvent(Sim sim) {
        foundersGone = true;
        foundersGoneMinute = sim.elapsedMinutes;
        foundersGoneEvents++;
        ancestors.clear();
        departedFounders.clear();
        Person lastDead = null;
        for (Person p : sim.people) {
            if (!Myth.isFounder(p)) continue;
            if (!p.alive && p.deathCause != null) {
                ancestors.add(p.firstName);
                if (lastDead == null || p.deathMinute > lastDead.deathMinute) lastDead = p;
            } else if (!p.alive && p.departed) {
                departedFounders.add(p.firstName);
            }
        }
        List<Person> born = livingIslandBorn(sim);
        String bornPart;
        if (born.isEmpty()) {
            bornPart = "Nobody born on the island is left to carry it on.";
        } else if (born.size() == 1) {
            bornPart = "Only " + born.get(0).firstName + ", born on the island, is left to carry it on.";
        } else {
            bornPart = born.size() + " people born on the island are left to carry it on — the first of them "
                    + born.get(0).firstName + ", and the youngest " + born.get(born.size() - 1).firstName + ".";
        }
        String lastPart;
        if (lastDead == null) {
            lastPart = "The last of the ten founders is gone — sailed away or lost, and never came back.";
        } else {
            String note = lastDead.deathNote == null || lastDead.deathNote.isEmpty()
                    ? "died" : lastDead.deathNote;
            lastPart = lastDead.firstName + " " + note + " on day " + dayOf(lastDead.deathMinute)
                    + ", and with " + Phrasing.obj(lastDead) + " the founders are gone.";
        }
        String ancestorPart = ancestors.isEmpty()
                ? "There are no dead founders to name as ancestors."
                : "The dead founders are ancestors now, and their names are spoken of in stories: " + joinNames(ancestors) + ".";
        String departedPart = departedFounders.isEmpty() ? ""
                : " " + joinNames(departedFounders) + " sailed away, fate unknown, and are spoken of with the same wondering.";
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pickLog(sim, sim.newPeopleRng,
                "The founders are gone. " + lastPart + " " + ancestorPart + departedPart + " " + bornPart,
                lastPart + " " + ancestorPart + departedPart + " The founders are gone — the ten who woke on the beach are all gone now, and the island belongs to the island-born. " + bornPart,
                "The founders are gone. " + lastPart + " From today the people of the island are the ones who were born here. " + ancestorPart + departedPart + " " + bornPart,
                lastPart + " That is the end of the beginning — the founders are gone. " + ancestorPart + departedPart + " " + bornPart,
                "The founders are gone. " + lastPart + " Their names will be told round the fire from now on, the way the arrival already is. " + ancestorPart + departedPart + " " + bornPart,
                lastPart + " " + ancestorPart + departedPart + " The founders are gone. The island-born are the people now. " + bornPart));
        // One thought from the new people: a single awake island-born
        // adult, else the oldest awake survivor.
        Person thinker = null;
        for (Person p : livingIslandBornAdults(sim)) {
            if (p.activity != Types.Activity.SLEEP) { thinker = p; break; }
        }
        if (thinker == null) {
            for (Person p : sim.alivePeople()) {
                if (Development.isAdult(p) && p.activity != Types.Activity.SLEEP) { thinker = p; break; }
            }
        }
        if (thinker != null && thinker.activity != Types.Activity.SLEEP) {
            String thought = Phrasing.pickLogOrNull(sim, sim.newPeopleRng,
                    "There is nobody left who was on the boat. It is only us now — the ones who were born here.",
                    "The founders are gone, and I was born on this island. That makes this my home in a way it never quite was theirs.",
                    "I never knew the world they came from. I only know this island, and now it is ours to keep.",
                    "They told us about the boat and the beach. Now we are the ones who will have to tell it.",
                    "The last founder is gone. We are the new people, and the story starts with us now.",
                    "Nobody left alive remembers landing here. I do not remember landing either — I was born here. That is the difference now.");
            if (thought != null) {
                thinker.mind.thoughts.add(new Thought(sim.elapsedMinutes, thinker.id, "reflection", thought, 0));
            }
        }
        // The colony names itself on the same day, if anyone is left to name it.
        if (sim.aliveCount() > 0 && colonyName.isEmpty()) nameColony(sim);
    }

    private static String joinNames(List<String> names) {
        if (names.isEmpty()) return "";
        if (names.size() == 1) return names.get(0);
        if (names.size() == 2) return names.get(0) + " and " + names.get(1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) sb.append(i == names.size() - 1 ? ", and " : ", ");
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ naming

    /** Staged entry (also used by the probe): the colony gives itself a name, once. */
    public void nameColony(Sim sim) {
        if (!colonyName.isEmpty()) return;
        List<Person> adults = livingIslandBornAdults(sim);
        Person giver = null;
        for (Person p : adults) {
            if (p.activity != Types.Activity.SLEEP) { giver = p; break; }
        }
        if (giver == null) {
            for (Person p : sim.alivePeople()) {
                if (Development.isAdult(p) && p.activity != Types.Activity.SLEEP) { giver = p; break; }
            }
        }
        if (giver == null) return; // nobody awake to name it; a later tick retries
        String name = NAME_FIRST[sim.newPeopleRng.nextInt(NAME_FIRST.length)]
                + NAME_SECOND[sim.newPeopleRng.nextInt(NAME_SECOND.length)];
        colonyName = name;
        colonyNameMinute = sim.elapsedMinutes;
        colonyNameGiverId = giver.id;
        namingEvents++;
        for (Person p : sim.people) {
            if (p.alive && Development.isAdult(p)) p.mind.hope = Mind.clamp(p.mind.hope + 1);
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, giver.id, Phrasing.pickLog(sim, sim.newPeopleRng,
                giver.firstName + " stood up by the fire and gave the colony a name: " + name
                        + ". From today, that is what the island-born call themselves.",
                "The colony has a name now. " + giver.firstName + " gave the colony a name by the fire — " + name
                        + " — and everyone round the fire said it back, to hear how it sounded.",
                giver.firstName + " gave the colony a name, and named the new people: " + name
                        + ". It was not a founder's word. It was an island-born word, for island-born people.",
                "They gave the colony a name today: " + name + ". " + giver.firstName
                        + " spoke it first, and the camp took it up like it had always been theirs.",
                giver.firstName + " stood and gave the colony a name: " + name
                        + ", and from today the island-born are not just the children of the founders — they are " + name + ".",
                "A name, at last, and it came from the island-born: " + giver.firstName + " gave the colony a name — "
                        + name + " — and nobody argued, because it fitted."));
    }

    // ------------------------------------------------------------ coming of age

    /** Record every island-born person who has just reached adulthood. */
    private void maybeComingOfAge(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive || !isIslandBorn(p)) continue;
            if (!Development.isAdult(p)) continue;
            if (comingOfAgeIds.contains(p.id)) continue;
            recordComingOfAge(sim, p);
        }
    }

    /** Staged entry (also used by the probe): mark one island-born person as come of age. */
    public void recordComingOfAge(Sim sim, Person p) {
        if (p == null || comingOfAgeIds.contains(p.id)) return;
        comingOfAgeIds.add(p.id);
        comingOfAgeMinutes.put(p.id, sim.elapsedMinutes);
        comingOfAgeEvents++;
        p.mind.hope = Mind.clamp(p.mind.hope + 1);
        String stage = Development.stageName(p);
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, p.id, Phrasing.pickLog(sim, sim.newPeopleRng,
                p.firstName + " came of age today — eighteen, island-born, and grown. " + Phrasing.subjCap(p)
                        + " is not a founder's child any more; " + Phrasing.subj(p) + " is one of the new people.",
                p.firstName + " came of age today — eighteen, and island-born through and through. The camp marked it: "
                        + Phrasing.subj(p) + " is grown now, and " + Phrasing.poss(p) + " work counts as an adult's.",
                "The camp marked a coming of age: " + p.firstName + " came of age on the island where " + Phrasing.subj(p)
                        + " was born, turning eighteen. " + Phrasing.subjCap(p) + " takes " + Phrasing.poss(p) + " place among the adults today.",
                p.firstName + " came of age — eighteen years old, born on this island, and never having lived anywhere else. "
                        + Phrasing.subjCap(p) + " is an adult of the new people now.",
                "Today " + p.firstName + " came of age — eighteen, born on the island, grown on the island, and from today "
                        + Phrasing.subj(p) + " stands as an adult among the island-born.",
                p.firstName + " came of age today. Eighteen, island-born, and taking " + Phrasing.poss(p)
                        + " full share of the work from today — a coming of age the founders never had, because they arrived already grown."));
    }

    // ------------------------------------------------------------ reflections

    /** An island-born adult occasionally says something about the founders, in ordinary talk. */
    private void maybeReflection(Sim sim) {
        if (!foundersGone || colonyName.isEmpty()) return;
        if (sim.elapsedMinutes - lastReflectionMinute < 7L * Sim.DAY_MINUTES) return;
        if (!sim.newPeopleRng.chance(REFLECTION_CHANCE)) return;
        Person speaker = null;
        for (Person p : livingIslandBornAdults(sim)) {
            if (p.activity != Types.Activity.SLEEP) { speaker = p; break; }
        }
        if (speaker == null) return;
        lastReflectionMinute = sim.elapsedMinutes;
        reflectionEvents++;
        String ancestor = ancestors.isEmpty() ? "the founders"
                : ancestors.get(sim.newPeopleRng.nextInt(ancestors.size()));
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, speaker.id, Phrasing.pickLogOrNull(sim, sim.newPeopleRng,
                speaker.firstName + " was telling the younger ones about " + ancestor + " again — the way the founders did things, and why.",
                speaker.firstName + " said " + ancestor + " would have done it this way, and the island-born listened, because the name still means something.",
                "Round the fire, " + speaker.firstName + " spoke of " + ancestor + " as an ancestor now, not a neighbour — and nobody thought that strange.",
                speaker.firstName + " keeps the founders' names alive, telling the children what " + ancestor + " was like when the camp was ten.",
                "The children asked " + speaker.firstName + " about the founders, and " + speaker.firstName + " told them about " + ancestor + " like a story " + Phrasing.subj(speaker) + " had lived.",
                speaker.firstName + " said the colony is " + colonyName + " now, but " + ancestor + "'s name is still spoken here every week."));
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        if (Myth.isFounder(p)) {
            if (p.alive && foundersAlive == 1 && p.id == lastFounderId) {
                sb.append("The last founder left alive. ");
            } else if (!p.alive && p.deathCause != null && foundersGone) {
                sb.append("One of the ten founders, now an ancestor in the myth. ");
            } else if (!p.alive && p.departed) {
                sb.append("One of the ten founders; sailed away, fate unknown. ");
            }
        }
        if (isIslandBorn(p)) {
            sb.append("Island-born. ");
            if (comingOfAgeIds.contains(p.id)) {
                Long m = comingOfAgeMinutes.get(p.id);
                sb.append("Came of age");
                if (m != null) sb.append(" on day ").append(dayOf(m));
                sb.append(". ");
            } else if (p.alive && Development.isAdult(p)) {
                sb.append("Grown, and one of the new people. ");
            }
        }
        if (!colonyName.isEmpty() && p.alive && Development.isAdult(p) && isIslandBorn(p)) {
            sb.append("Of ").append(colonyName).append(". ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about the new people (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (foundersGone) {
            if (colonyName.isEmpty()) {
                sb.append("The founders are gone, and the island-born are deciding what to call themselves. ");
            } else {
                sb.append("The founders are gone. The colony calls itself ").append(colonyName).append(". ");
            }
        } else if (foundersAlive == 1 && lastFounderId >= 0) {
            Person last = sim.getPerson(lastFounderId);
            if (last != null) sb.append(last.firstName).append(" is the last founder left. ");
        } else if (foundersAlive < 10) {
            sb.append(foundersAlive).append(" of the ten founders are still alive. ");
        }
        if (comingOfAgeEvents > 0) {
            sb.append(comingOfAgeEvents).append(comingOfAgeEvents == 1 ? " island-born has" : " island-born have")
                    .append(" come of age. ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("foundersAlive", foundersAlive);
        m.put("lastFounderId", lastFounderId);
        m.put("lastFounderMinute", lastFounderMinute);
        m.put("foundersGone", foundersGone);
        m.put("foundersGoneMinute", foundersGoneMinute);
        m.put("colonyName", colonyName);
        m.put("colonyNameMinute", colonyNameMinute);
        m.put("colonyNameGiverId", colonyNameGiverId);
        List<Object> an = new ArrayList<>();
        an.addAll(ancestors);
        m.put("ancestors", an);
        List<Object> dp = new ArrayList<>();
        dp.addAll(departedFounders);
        m.put("departedFounders", dp);
        List<Object> co = new ArrayList<>();
        co.addAll(comingOfAgeIds);
        m.put("comingOfAgeIds", co);
        Map<String, Object> cm = new HashMap<>();
        for (Map.Entry<Integer, Long> e : comingOfAgeMinutes.entrySet()) {
            cm.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("comingOfAgeMinutes", cm);
        m.put("lastReflectionMinute", lastReflectionMinute);
        m.put("lastFounderEvents", lastFounderEvents);
        m.put("foundersGoneEvents", foundersGoneEvents);
        m.put("namingEvents", namingEvents);
        m.put("comingOfAgeEvents", comingOfAgeEvents);
        m.put("reflectionEvents", reflectionEvents);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        foundersAlive = Json.integer(m, "foundersAlive", 10);
        lastFounderId = Json.integer(m, "lastFounderId", -1);
        lastFounderMinute = Json.lng(m, "lastFounderMinute", -1);
        foundersGone = Json.bool(m, "foundersGone", false);
        foundersGoneMinute = Json.lng(m, "foundersGoneMinute", -1);
        colonyName = Json.str(m, "colonyName", "");
        colonyNameMinute = Json.lng(m, "colonyNameMinute", -1);
        colonyNameGiverId = Json.integer(m, "colonyNameGiverId", -1);
        ancestors.clear();
        for (Object o : Json.list(m, "ancestors")) {
            if (o instanceof String) ancestors.add((String) o);
        }
        departedFounders.clear();
        for (Object o : Json.list(m, "departedFounders")) {
            if (o instanceof String) departedFounders.add((String) o);
        }
        comingOfAgeIds.clear();
        for (Object o : Json.list(m, "comingOfAgeIds")) {
            if (o instanceof Number) comingOfAgeIds.add(((Number) o).intValue());
        }
        comingOfAgeMinutes.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "comingOfAgeMinutes").entrySet()) {
            try {
                comingOfAgeMinutes.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue());
            } catch (Exception ignored) {}
        }
        lastReflectionMinute = Json.lng(m, "lastReflectionMinute", -100000);
        lastFounderEvents = Json.integer(m, "lastFounderEvents", 0);
        foundersGoneEvents = Json.integer(m, "foundersGoneEvents", 0);
        namingEvents = Json.integer(m, "namingEvents", 0);
        comingOfAgeEvents = Json.integer(m, "comingOfAgeEvents", 0);
        reflectionEvents = Json.integer(m, "reflectionEvents", 0);
        // A save that predates a counter loads with the group unstarted;
        // counters follow the records they count when the record exists.
        if (lastFounderEvents == 0 && lastFounderId >= 0) lastFounderEvents = 1;
        if (foundersGoneEvents == 0 && foundersGone) foundersGoneEvents = 1;
        if (namingEvents == 0 && !colonyName.isEmpty()) namingEvents = 1;
        if (comingOfAgeEvents == 0 && !comingOfAgeIds.isEmpty()) comingOfAgeEvents = comingOfAgeIds.size();
    }
}

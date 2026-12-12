package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v2.0 voice pass, step 2 (Pedro, 2026-12-09: "they feel like code").
 *
 * <p>Conversation that comes from what is actually true right now. The
 * old generator picked a topic at random and filled a template; two
 * people could trade pleasantries about the view with no fire, no food
 * and a friend dying ten feet away. Here every exchange starts from a
 * real fact of the moment — the listener's injury, a sick or dead
 * third person, the dead fire, the empty store, the storm overhead, a
 * debt or a grudge between the two — and the reply answers the opener
 * in the listener's own mood.
 *
 * <p>Rules: a line may only state what is so; nobody promises a
 * specific deed the engine will not carry out beyond ordinary intent;
 * a line is not spoken again (by anyone) within {@link #QUIET_MINUTES}.
 * Draws only on {@code sim.aliveRng}.
 */
final class Talk {
    private Talk() {}

    /** A grounded line rests this long before anyone says it again. */
    static final long QUIET_MINUTES = 5L * 1440;

    /** Topic of the last exchange built here, for the affinity nudge. */
    static String lastTopic = "work";

    private static final class Subject {
        final String topic; final double weight;
        final String[] openers; final String[] replies; final String[] closers;
        Subject(String topic, double weight, String[] openers, String[] replies, String[] closers) {
            this.topic = topic; this.weight = weight;
            this.openers = openers; this.replies = replies; this.closers = closers;
        }
    }

    private static String[] s(String... a) { return a; }

    /** Mood of the one answering: 0 steady, 1 wry, 2 bleak, 3 sharp. */
    private static int tone(Person b, Person a) {
        Mind m = b.mind;
        if (b.affinityTo(a.id) <= -15) return 3;
        if (m.hope < 35 || m.stress > 72 || m.willToLive < 40) return 2;
        if (m.personality != null && m.personality.humor > 50 && m.morale > 45) return 1;
        return 0;
    }

    /** Pick the reply set for the tone: sets are given steady, wry, bleak, sharp. */
    private static String[] byTone(int tone, String[] steady, String[] wry, String[] bleak, String[] sharp) {
        switch (tone) {
            case 1: return wry;
            case 2: return bleak;
            case 3: return sharp;
            default: return steady;
        }
    }

    private static BodyCondition worst(Person p, Types.ConditionType... types) {
        BodyCondition w = null;
        for (BodyCondition c : p.body.conditions) {
            for (Types.ConditionType t : types) {
                if (c.type != t) continue;
                if (WoundCare.isInsectBite(c)) continue;
                if (w == null || c.severity > w.severity) w = c;
            }
        }
        return w;
    }

    private static String partOf(BodyCondition c, String fallback) {
        return c == null || c.part == null ? fallback : c.part.displayName;
    }

    private static boolean present(Sim sim, Person p) {
        return p.alive && !p.departed && !p.exiled && !Escape.isAway(sim, p.id);
    }

    /** Did this person have a log entry of this category in the last day
     *  (optionally mentioning a name)? What a line claims must have happened. */
    private static boolean didToday(Sim sim, Person p, String category, String mention) {
        for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 1440)) {
            if (e.personId != p.id || !category.equals(e.category)) continue;
            if (mention == null || e.text.contains(mention)) return true;
        }
        return false;
    }

    /** Someone other than these two who tried the fire in the last day, or null. */
    private static Person otherFireTrier(Sim sim, Person a, Person b) {
        for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 1440)) {
            if (!EventLog.FIRE.equals(e.category) || e.personId < 0) continue;
            if (e.personId == a.id || e.personId == b.id) continue;
            if (e.text.contains("got a fire going")) continue; // a success is not "tried and failed"
            Person c = sim.getPerson(e.personId);
            if (c != null && c.alive) return c;
        }
        return null;
    }

    // ------------------------------------------------ words lead to actions

    /** What a spoken line commits its speaker to, or null. */
    private static Types.Activity commitment(String line) {
        if (line == null) return null;
        if (line.startsWith("I will try the shallows") || line.contains("I will try the shallows next")) return Types.Activity.FISH;
        if (line.startsWith("I will go past the stream") || line.startsWith("I will go. ")
                || line.contains("I will go again")) return Types.Activity.FORAGE;
        if (line.startsWith("I will go up to the stream") || line.contains("I will fill what we have")) return Types.Activity.COLLECT_WATER;
        if (line.contains("I will, once this is done") || line.contains("I will have a go before dark")
                || line.startsWith("I will try again") || line.contains("I will try again when")
                || line.equals("Let me have a go after you.")) return Types.Activity.MAKE_FIRE;
        if (line.equals("I will look for dry tinder.")) return Types.Activity.COLLECT_FIREWOOD;
        return null;
    }

    private static void notePromises(Sim sim, Person a, Person b, String[] lines) {
        for (int i = 0; i < lines.length; i++) {
            Types.Activity c = commitment(lines[i]);
            if (c == null) continue;
            if (i % 2 == 0) Realism.promise(sim, a, c, b); else Realism.promise(sim, b, c, a);
        }
    }

    private static String categoryOf(Types.Activity act) {
        switch (act) {
            case MAKE_FIRE: return EventLog.FIRE;
            case COLLECT_WATER: return EventLog.WATER;
            default: return EventLog.FOOD;
        }
    }

    /** How the promised job went: +1 good, -1 came to nothing, 0 still out doing it. */
    private static int outcome(Sim sim, Person b) {
        Types.Activity act = b.promiseActivity;
        if (b.activity == act) return 0;
        if (act == Types.Activity.MAKE_FIRE) return sim.island.fireLit ? 1 : -1;
        if (act == Types.Activity.COLLECT_FIREWOOD) return 1;
        String cat = categoryOf(act);
        int result = -1;
        for (EventLog.Entry e : sim.log.since(Realism.promiseStartMinute(b))) {
            if (e.personId != b.id || !cat.equals(e.category)) continue;
            String t = e.text;
            boolean empty = t.contains("nothing") || t.contains("empty") || t.contains("no luck")
                    || t.contains("failed") || t.contains("gave up");
            result = empty ? -1 : 1;
        }
        return result;
    }

    /** The follow-up: A asks B how the thing B promised went, and B answers truthfully. */
    private static String[] followUp(Sim sim, Person a, Person b, int tone) {
        if (b.promiseActivity == null || b.promiseToId != a.id) return null;
        Types.Activity act = b.promiseActivity;
        if (Realism.promiseLapsed(sim, b)) {
            String what = act == Types.Activity.MAKE_FIRE ? "try the fire"
                    : act == Types.Activity.COLLECT_WATER ? "go for water"
                    : act == Types.Activity.COLLECT_FIREWOOD ? "find dry wood" : "go out for food";
            Realism.clearPromise(b);
            a.mind.rememberEvent(b.firstName + " said " + Phrasing.subj(b) + " would " + what + " and never did.",
                    Memory.CONFLICT, 35, sim.elapsedMinutes, b.id);
            lastTopic = "terse";
            return new String[]{"You said you would " + what + ".",
                    byTone(tone, s("I know. I did not get to it. I am sorry."), s("I did say that. I say a lot of things."),
                            s("I could not make myself. I am sorry."), s("Do not start. Something came up."))[0],
                    "We were counting on it."};
        }
        if (!Realism.promiseStarted(b)) return null;
        int out = outcome(sim, b);
        if (out == 0) return null;
        Realism.clearPromise(b);
        String ask, yes, no;
        switch (act) {
            case FISH:
                ask = "Did the shallows give anything?";
                yes = byTone(tone, s("Enough for a meal or two. Better than nothing."), s("They were biting, for once. I think they felt sorry for me."),
                        s("A little. It will not go far."), s("It is in the store. Go and count it."))[0];
                no = byTone(tone, s("Nothing. Not a bite."), s("I stood there two hours and fed the fish."),
                        s("Nothing. There is never anything when it matters."), s("No. And I do not want to hear about it."))[0];
                break;
            case COLLECT_WATER:
                ask = "Did you get up to the stream?";
                yes = byTone(tone, s("There is water now. Go easy on it."), s("Full, and I only spilled some of it on myself."),
                        s("It is done. It will be gone again by tomorrow."), s("It is done."))[0];
                no = byTone(tone, s("I went, and it came to nothing. I will go again."), s("The stream and I had a disagreement."),
                        s("I could not manage it. I am sorry."), s("No."))[0];
                break;
            case MAKE_FIRE:
                ask = "Did it catch?";
                yes = byTone(tone, s("It caught. Go and look at it."), s("It caught. I am as surprised as you are."),
                        s("It caught. For now."), s("It is lit, is it not?"))[0];
                no = byTone(tone, s("Not this time. Smoke, and then nothing."), s("Smoke. Again. I am getting very good at smoke."),
                        s("No. I do not think I have it in me."), s("No. You try it."))[0];
                break;
            case COLLECT_FIREWOOD:
                ask = "Did you find any dry wood?";
                yes = byTone(tone, s("Some. It is by the fire pit."), s("Dry is a strong word. Less wet."),
                        s("A little. Everything is damp."), s("It is by the pit."))[0];
                no = yes;
                break;
            default:
                ask = "Find anything out there?";
                yes = byTone(tone, s("Some fruit. Not much, but it is in the store."), s("The trees were generous. For trees."),
                        s("A little. Less than last time."), s("It is in the store."))[0];
                no = byTone(tone, s("Nothing worth carrying back."), s("Leaves. I found a great many leaves."),
                        s("Nothing. I looked everywhere I know."), s("No. Go yourself next time."))[0];
        }
        lastTopic = out > 0 ? "warm" : "work";
        if (out > 0) {
            a.mind.rememberEvent(b.firstName + " said " + Phrasing.subj(b) + " would go, and went, and came back with something.",
                    Memory.KINDNESS_RECEIVED, 30, sim.elapsedMinutes, b.id);
        }
        return new String[]{ask, out > 0 ? yes : no,
                out > 0 ? "Good. Thank you for going." : "You went. That counts for something."};
    }

    /** Something B did that A still carries, said to B's face: a memory of
     *  A's that begins with B's name becomes "You ...". Null when A holds
     *  nothing of the kind. Sets {@code historyGood}. */
    private static boolean historyGood;
    private static Memory historyMemory;
    /** A deed is thanked, or thrown back, to someone's face once — not weekly. */
    private static final int SAID_TO_FACE = 100;
    private static String sharedHistory(Sim sim, Person a, Person b) {
        historyMemory = null;
        // And the two of them do not rake over the past more than once a month.
        if (Phrasing.usedWithin(sim, "history " + a.id + " to " + b.id, 30L * 1440)) return null;
        Memory best = null;
        String lead = b.firstName + " ";
        for (Memory m : a.mind.episodic) {
            if (m.text == null || m.weight < 40 || !m.people.contains(b.id)) continue;
            if (m.retellCount >= SAID_TO_FACE) continue;
            // The same kind of deed between the same two is raised once in half a year.
            if (Phrasing.usedWithin(sim, "history " + a.id + " to " + b.id + " " + Math.abs(m.text.hashCode()), 180L * 1440)) continue;
            if (!m.text.startsWith(lead) || m.text.contains(" vs. ") || m.text.contains(a.firstName)) continue;
            if (!(m.text.contains(" me") || m.text.contains(" my ") || m.text.contains(" I "))) continue;
            boolean good = Memory.KINDNESS_RECEIVED.equals(m.kind) || Memory.JOY.equals(m.kind)
                    || Memory.REPAIR.equals(m.kind) || Memory.SURVIVAL.equals(m.kind);
            boolean bad = Memory.BETRAYAL.equals(m.kind) || Memory.CONFLICT.equals(m.kind);
            if (!good && !bad) continue;
            if (best == null || m.weight > best.weight) { best = m; historyGood = good; }
        }
        historyMemory = best;
        if (best == null) return null;
        String rest = best.text.substring(lead.length());
        if (rest.startsWith("was ")) rest = "were " + rest.substring(4);
        if (rest.startsWith("is ")) rest = "are " + rest.substring(3);
        if (rest.startsWith("has ")) rest = "have " + rest.substring(4);
        // "Frank gave me his meal" said to Frank is "You gave me your meal".
        rest = rest.replace(" his ", " your ").replace(" her ", " your ").replace(" their ", " your ")
                .replace(" himself", " yourself").replace(" herself", " yourself")
                .replace(" from him.", " from you.").replace(" from her.", " from you.").replace(" from them.", " from you.")
                .replace(" from him,", " from you,").replace(" from her,", " from you,");
        String you = "You " + rest;
        if (!you.endsWith(".") && !you.endsWith("!") && !you.endsWith("?")) you += ".";
        return you;
    }

    /** A child and a grown-up (or two children). Plain, short, true. */
    private static String[] childTalk(Sim sim, Person a, Person b) {
        long now = sim.elapsedMinutes;
        boolean aChild = a.ageYears < 13, bChild = b.ageYears < 13;
        List<String[]> opts = new ArrayList<>();
        if (aChild && !bChild) {
            BodyCondition hurt = worst(b, Types.ConditionType.FRACTURE, Types.ConditionType.SPRAIN,
                    Types.ConditionType.CUT, Types.ConditionType.BURN);
            if (hurt != null && hurt.severity >= 18) {
                String part = partOf(hurt, "arm");
                opts.add(s("Does your " + part + " hurt?", hurt.severity > 40
                        ? "It does. But it is getting better, a little every day." : "A bit. Less than yesterday.", "Can I see?"));
            }
            for (Person d : sim.people) {
                if (d.alive || d.deathCause == null || now - d.deathMinute > 10L * 1440) continue;
                opts.add(s("Is " + d.firstName + " coming back?", "No. " + d.firstName + " died. I am sorry.", "I miss " + d.firstName + "."));
                opts.add(s("Where did " + d.firstName + " go?", d.firstName + " died, little one. We said goodbye. You were there.", null));
                break;
            }
            if (a.body.hunger < 40) {
                opts.add(s("I am hungry.", sim.island.totalMeals(now) > 0
                        ? "I know. Come on, there is something in the store." : "I know. So am I. We will eat when the others get back.", null));
            }
            if (!sim.island.fireLit && sim.isNight()) {
                opts.add(s("Why is there no fire?", "It went out, and it is hard to light again. We will try in the morning.", "I do not like the dark."));
            }
            if (sim.island.storm) {
                opts.add(s("Is the wind going to take the roof?", "No. It is only noise. Stay close to me.", null));
            }
            if (b.motherId < 0) { // b came from the old world
                opts.add(s("What was it like where you came from?", "Loud. Lights everywhere, all night. More food than you could carry.", "Why did you leave?"));
                opts.add(s("Did you have a house?", "A small one. With a door that locked, and water that came out of the wall.", "Out of the wall?"));
            }
        } else if (!aChild && bChild) {
            if (sim.island.storm) opts.add(s("Stay under cover until this passes.", "I want to watch the waves.", "From here. Not one step closer."));
            if (b.body.hunger < 40) opts.add(s("Have you eaten today?", "A little bit.", "Then come and have some more."));
            opts.add(s("Stay where I can see you.", "I am not a baby.", "I know. Stay where I can see you anyway."));
            if (a.activity == Types.Activity.FORAGE) opts.add(s("Do you want to learn which ones are ripe?", "Can I carry the basket?", "You can carry the basket."));
            if (a.activity == Types.Activity.FISH) opts.add(s("Stand still, or they will see you.", "I am standing still.", "Stiller."));
        } else {
            opts.add(s("Do you want to see what I found?", "What is it?", "A crab. It is dead. I think."));
            opts.add(s("I bet I can run to the rocks faster than you.", "No you cannot.", null));
        }
        if (opts.isEmpty()) return null;
        int start = sim.aliveRng.nextInt(opts.size());
        for (int i = 0; i < opts.size(); i++) {
            String[] o = opts.get((start + i) % opts.size());
            if (Phrasing.usedWithin(sim, o[0], QUIET_MINUTES)) continue;
            lastTopic = "warm";
            return o[2] == null ? new String[]{o[0], o[1]} : o;
        }
        return null;
    }

    /** Build one grounded exchange for A (opens) and B (answers), or null. */
    static String[] grounded(Sim sim, Person a, Person b) {
        lastTopic = "work"; // never carried over from the last conversation, or from another island
        String[] g = groundedInner(sim, a, b);
        if (g != null) notePromises(sim, a, b, g);
        return g;
    }

    private static String[] groundedInner(Sim sim, Person a, Person b) {
        long now = sim.elapsedMinutes;
        int tone = tone(b, a);
        String[] fu = followUp(sim, a, b, tone);
        if (fu != null) return fu;
        if (a.ageYears < 13 || b.ageYears < 13) return childTalk(sim, a, b);
        List<Subject> subjects = new ArrayList<>();
        boolean close = Math.min(a.affinityTo(b.id), b.affinityTo(a.id)) >= 0;

        // ---- the listener's own body --------------------------------
        BodyCondition hurt = worst(b, Types.ConditionType.FRACTURE, Types.ConditionType.SPRAIN,
                Types.ConditionType.CUT, Types.ConditionType.BITE, Types.ConditionType.BURN);
        if (hurt != null && hurt.severity >= 18 && close) {
            String part = partOf(hurt, "wound");
            String[] replies;
            if (hurt.severity > 50) {
                replies = byTone(tone,
                        s("It is bad today. I am not going to pretend otherwise.", "Worse than yesterday. I felt it all night."),
                        s("It hates me. The feeling is mutual.", "On a scale of one to ten? I would like a new scale."),
                        s("It is not getting better. I think we both know that.", "I try not to look at it."),
                        s("How do you think it is?", "It is my problem. Leave it."));
            } else if (hurt.severity > 25) {
                replies = byTone(tone,
                        s("Sore, but I can put a little weight on it.", "It aches when the weather turns. Otherwise I manage."),
                        s("It complains. I ignore it. We have an arrangement.", "It has opinions about stairs. Luckily there are none."),
                        s("Same as yesterday. Same as tomorrow, probably.", "I have stopped expecting it to change."),
                        s("It is fine.", "I can still do my share, if that is what you are asking."));
            } else {
                replies = byTone(tone,
                        s("Nearly there. I forget about it for an hour at a time now.", "Much better. I slept through, for once."),
                        s("Good enough to work, bad enough to complain about.", "Almost healed. I will miss the sympathy."),
                        s("Better. I do not trust it yet.", "Better, I suppose. Something else will go next."),
                        s("It is fine.", "Healing. No thanks to anyone."));
            }
            subjects.add(new Subject("warm", 3.0,
                    s("How is the " + part + " today?", "Is the " + part + " giving you any peace?",
                            "You are favouring that " + part + " again.", "Did you sleep at all, with the " + part + "?",
                            "Let me see the " + part + ". Is it any better?"),
                    replies,
                    s("Sit when you can. Nobody is counting.", "Tell me if it gets worse. Do not be brave about it.",
                            "Good. Go easy on it anyway.", null, null)));
        }
        BodyCondition sick = worst(b, Types.ConditionType.FEVER, Types.ConditionType.ILLNESS,
                Types.ConditionType.FOOD_POISONING, Types.ConditionType.INFECTION);
        if (sick != null && sick.severity >= 25 && close) {
            boolean gut = sick.type == Types.ConditionType.FOOD_POISONING;
            subjects.add(new Subject("warm", 3.5,
                    gut ? s("You look grey. Is it your stomach?", "You have not kept anything down today, have you?",
                                    "Was it the fish? You look terrible.")
                        : s("You are burning up. Have you had any water?", "You do not look right. What is it?",
                                    "You were shivering in your sleep. How do you feel?", "Sit down before you fall down. You are ill."),
                    gut ? byTone(tone,
                                    s("Something I ate. It will pass.", "Nothing stays down. Give it a day."),
                                    s("My stomach and I are not on speaking terms.", "I am never eating anything again. Until dinner."),
                                    s("I feel hollowed out. I cannot keep even water down.", "If this is how it ends, it is undignified."),
                                    s("I am fine. Stop hovering.", "It is a bad stomach. Leave me be."))
                        : byTone(tone,
                                    s("My head is splitting and I cannot get warm.", "Weak. Everything aches. I will be all right."),
                                    s("I have felt better. I have also felt worse, but not recently.", "Hot, cold, hot again. Very thorough."),
                                    s("I am frightened, if you want the truth. It is not easing.", "I keep thinking how far we are from a doctor."),
                                    s("I will be fine. Stop looking at me like that.", "I do not need a nurse.")),
                    s("Lie down. Drink something, even if it is a sip.", "Stay out of the sun today.", "Rest. The work will keep.", null)));
        }
        if (b.body.hasCondition(Types.ConditionType.EXHAUSTION) && close) {
            subjects.add(new Subject("warm", 1.5,
                    s("You were up half the night again.", "When did you last sleep properly?", "You are asleep on your feet."),
                    byTone(tone,
                            s("I cannot switch my head off.", "I lie there listening to the sea. It does not help."),
                            s("Sleep and I are seeing other people.", "I will sleep when the insects do."),
                            s("Every time I close my eyes I am back on the boat.", "What is the point of rest? It all starts again tomorrow."),
                            s("I am fine.", "I pull my weight. That is all you need to know.")),
                    s("Sleep this afternoon. Nobody will mind.", "Close your eyes for an hour, at least.", null)));
        }
        if (b.body.hunger < 28 && close) {
            subjects.add(new Subject("warm", 1.8,
                    s("When did you last eat?", "You are shaking. Have you eaten today?", "You skipped your share again, did you not?"),
                    byTone(tone,
                            s("Yesterday. I think.", "This morning. A mouthful. I am all right."),
                            s("I had a very filling smell of fish earlier.", "I am saving room for a banquet."),
                            s("I stopped feeling hungry a while ago. That worries me a little.", "It does not matter. There is not enough anyway."),
                            s("Do not start. Everyone is hungry.", "I eat when there is food. There is no food.")),
                    s("Eat first next time. I mean it.", "You are no use to anyone if you fall over.", null)));
        }
        if (b.pregnant && b.dueMinute > 0 && b.dueMinute - now < 150L * 1440 && close) {
            subjects.add(new Subject("warm", 1.6,
                    s("How are you feeling? Really.", "Is the baby letting you sleep?", "Not long now. How are you holding up?"),
                    byTone(tone,
                            s("Tired. Hungry. Glad, underneath all that.", "It kicks all night. I do not mind."),
                            s("Like I am carrying a coconut uphill.", "It kicks whenever I sit down. A critic already."),
                            s("Frightened, if you want the truth. There is no hospital here.", "I try not to think about the birth. I think about it all the time."),
                            s("I am pregnant, not broken.", "Fine. Everyone keeps asking.")),
                    s("We will be there when it comes. All of us.", "Tell me if you need anything carried.", null)));
        }

        // ---- a third person: dying, sick, dead, newborn -------------
        Person sickC = null; double sickScore = 0; Person deadC = null; long deadAt = -1; Person babyC = null;
        for (Person c : sim.people) {
            if (c.id == a.id || c.id == b.id) continue;
            if (!c.alive) {
                if (c.deathCause != null && c.deathMinute > deadAt && now - c.deathMinute < 10L * 1440) {
                    deadC = c; deadAt = c.deathMinute;
                }
                continue;
            }
            if (!present(sim, c)) continue;
            if (c.motherId >= 0 && c.ageYears == 0 && c.ageDays < 60) babyC = c;
            BodyCondition cc = worst(c, Types.ConditionType.FEVER, Types.ConditionType.ILLNESS,
                    Types.ConditionType.INFECTION, Types.ConditionType.FRACTURE);
            if (cc != null && cc.severity >= 45 && cc.severity > sickScore) { sickC = c; sickScore = cc.severity; }
        }
        if (deadC != null && deadC.ageYears < 13) {
            String c = deadC.firstName;
            subjects.add(new Subject("warm", 4.0,
                    s("I keep hearing " + c + ". I turn round and there is nobody there.", "I cannot stop thinking about " + c + ".",
                            c + " was so small.", "Do you think we could have done anything for " + c + "?"),
                    tone == 3 ? s("Do not. Not today.", "We all lost " + c + ".")
                              : s("I know. So do I.", "There was nothing anyone could do. I keep telling myself that.",
                                      "I do not have any words for it. I am sorry."),
                    s("I just needed to say the name out loud.", null, null)));
        } else if (deadC != null) {
            String c = deadC.firstName;
            subjects.add(new Subject("warm", 4.0,
                    s("I keep expecting to see " + c + " by the fire.", "It is too quiet without " + c + ".",
                            "I never said a proper goodbye to " + c + ".", "I dreamt about " + c + " last night.",
                            "Do you think we could have done anything for " + c + "?"),
                    byTone(tone,
                            s("So do I. Every morning.", "I still look for " + c + " when we count heads.",
                                    "I do not know. I have asked myself the same thing."),
                            s(c + " would have hated all this moping. Would have said so, too.", "I keep saving up things to tell " + c + ". Stupid habit."),
                            s("It will be one of us next. That is what I keep thinking.", "I cannot talk about " + c + " yet. I am sorry."),
                            s("Talking will not bring " + c + " back.", "We all lost " + c + ". Not only you.")),
                    s("We should put something on the grave.", "I am glad you said it. I thought it was only me.", "All right. Later, then.", null)));
        }
        if (sickC != null) {
            String c = sickC.firstName;
            boolean child = sickC.ageYears < 13;
            subjects.add(new Subject("warm", 3.5,
                    s("Have you seen " + c + " today? It is not getting better.", c + " has hardly moved since yesterday.",
                            "I am worried about " + c + ".", "Did " + c + " take any water this morning?"),
                    byTone(tone,
                            (didToday(sim, b, EventLog.HEALTH, c) || didToday(sim, b, EventLog.SOCIAL, c)
                                    || (b.activity == Types.Activity.COMFORT && b.activityTargetId == sickC.id))
                                    ? s("I was with " + c + " earlier. No change.", "I have been over. I do not know what else to do.")
                                    : s("I have not been over yet today. I should.", "I do not know. I have been afraid to look."),
                            s(c + " is too stubborn to stay down long.", "If complaining were medicine, " + c + " would be cured."),
                            s("I have seen that look before. I do not like it.", child ? "I cannot watch a child go through this. I cannot." : "I think we should be ready for the worst."),
                            s("I am doing what I can. What are you doing?", "Worrying does not help " + c + ".")),
                    s("One of us should stay close tonight.", "Wake me if anything changes.", "Give it another day.", null)));
        }
        if (babyC != null) {
            String c = babyC.firstName;
            subjects.add(new Subject("warm", 1.2,
                    s("Did you hear " + c + " in the night?", "Have you held " + c + " yet?", c + " has a pair of lungs, I will say that."),
                    byTone(tone,
                            s("The whole island heard. I did not mind it.", "It sounds like something starting. I like it."),
                            s("I think the fish heard.", "Loudest thing on the island, and the smallest."),
                            s("I keep thinking how small " + c + " is, and how far we are from anything.", "I am afraid to get attached. Is that a terrible thing to say?"),
                            s("Hard to miss.", "Someone should keep it quiet at night.")),
                    s("A baby, out here. Imagine.", null)));
        }

        // ---- the camp's situation -----------------------------------
        int alive = sim.aliveCount();
        int meals = (int) sim.island.totalMeals(now);
        boolean wet = sim.island.storm || sim.island.rainMmPerHour > 2;
        String[] fireReplies;
        boolean bTriedFire = didToday(sim, b, EventLog.FIRE, null) || b.activity == Types.Activity.MAKE_FIRE;
        if (bTriedFire) {
            // B really did try it today.
            fireReplies = byTone(tone,
                    wet ? s("Nothing but smoke. Everything is soaked.", "Not in this rain. I will try again when it stops.")
                        : s("Not yet. I had a wisp of smoke and lost it.", "I will try again when my hands stop shaking."),
                    s("I have made a great deal of smoke, if that counts.", "The fire and I are still negotiating."),
                    s("It will not catch. Nothing I do catches.", "Maybe we were only lucky the first time."),
                    s("You are welcome to try it yourself.", "I am working on it."));
        } else {
            Person trier = otherFireTrier(sim, a, b);
            if (trier != null) {
                String c = trier.firstName;
                fireReplies = byTone(tone,
                        s(c + " had a go earlier. Nothing but smoke.", "Ask " + c + ". I have not touched it today."),
                        s(c + " has been at it. I am told the smoke was excellent.", c + " tried. The fire declined."),
                        s(c + " tried and got nowhere. I doubt I would do better.", "If " + c + " cannot get it lit, I do not know who can."),
                        s("That is " + c + "'s job today, not mine.", "Ask " + c + "."));
            } else {
                fireReplies = byTone(tone,
                        wet ? s("Nobody has tried. Not in this rain.", "Everything is soaked. It will have to wait.")
                            : s("Nobody has tried yet today. I will, once this is done.", "Not yet. I will have a go before dark."),
                        s("It has not lit itself, if that is what you mean.", "I was hoping you were going to say you had."),
                        s("Nobody has the heart to try again.", "What is the use? It went out last time too."),
                        s("Why are you asking me?", "I have not touched it. Have you?"));
            }
        }
        if (!sim.island.fireLit) {
            subjects.add(new Subject("work", sim.isNight() ? 3.0 : 2.0,
                    sim.dayNumber() < 2
                            ? s("Any luck with the fire?", "We need a fire before dark.", "Who is trying the fire?")
                            : s("Any luck with the fire?", "We need that fire back before dark.", "No fire again. I am sick of eating everything cold.",
                            "Who is trying the fire today?", "Another night without a fire. We cannot keep doing this."),
                    fireReplies,
                    bTriedFire ? s("I will look for dry tinder.", "Let me have a go after you.", "Keep at it. We need it.", null)
                               : s("I will look for dry tinder.", "Then one of us had better, before dark.", "We cannot go a night like this.", null)));
        }
        if (meals * 2 < alive) {
            subjects.add(new Subject("food", 2.6,
                    meals == 0
                            ? s("There is nothing in the store. Nothing.", "The store is empty again.", "Who is going out for food today?")
                            : s(meals + (meals == 1 ? " meal" : " meals") + " for " + alive + " of us. That will not see out tomorrow.",
                                    "The store is nearly bare.", "Who is going out for food today?"),
                    didToday(sim, b, EventLog.FOOD, null)
                            ? byTone(tone,
                                    s("I have been out once already. I will go again.", "What I brought back did not go far. I will try the shallows next."),
                                    s("I went. The island was not feeling generous.", "I have been. The fish and I are not on good terms."),
                                    s("I was out today. There is less every time.", "I went, and it was not enough. It is never enough."),
                                    s("I have already been out today. Someone else can take a turn.", "I went this morning. Ask somebody who did not."))
                            : byTone(tone,
                                    s("I will try the shallows at low tide.", "I will go past the stream and see what is on the trees."),
                                    s("I hear the fish are biting somewhere. Not here.", "I will go. If I am not back, I found a restaurant."),
                                    s("And if there is nothing out there either?", "I will go. I do not expect much."),
                                    s("Why is it always me you ask?", "Go yourself, if you are so worried.")),
                    s("Take someone with you.", "Then we eat when you get back.", "We will manage. We have so far.", null)));
        }
        if (sim.island.storedWaterLitres(now) < 1 && (a.body.thirst < 50 || b.body.thirst < 50)) {
            subjects.add(new Subject("work", 1.8,
                    s("The water is gone again.", "We have to stop running the water down to nothing.", "Is there anything left to drink?"),
                    byTone(tone,
                            s("I will go up to the stream.", "Not a drop. I will fill what we have."),
                            s("Plenty of water. All of it salt.", "We are surrounded by the stuff and dying of thirst. Very funny, island."),
                            s("My mouth is like sand. I cannot think straight.", "We keep making the same mistake."),
                            s("Why is that mine to fix?", "Then go and fetch some.")),
                    s("Go before the heat comes up.", "Bring back as much as you can carry.", null)));
        }
        if (sim.island.storm) {
            subjects.add(new Subject("island", 1.8,
                    s("This is not letting up.", "Is the shelter going to hold?", "Listen to that wind."),
                    byTone(tone,
                            s("It has held so far. It will hold.", "There is nothing more we can do for it now."),
                            s("If the roof goes, at least we will have a view.", "Lovely weather. I may go for a swim."),
                            s("I hate the noise of it. I hate every second.", "One day one of these will take everything we have."),
                            s("It will hold or it will not.", "Complaining will not stop it.")),
                    s("Stay under. There is nothing to do out there.", "It will blow itself out by morning.", null)));
        }

        // ---- between the two of them --------------------------------
        if (a.mind.resentmentTo(b.id) > 45 || a.affinityTo(b.id) <= -25) {
            subjects.add(new Subject("terse", 2.5,
                    s("Are we going to talk about it or not?", "You have barely looked at me in days.",
                            "I have not forgotten what you did.", "You and I need to settle something."),
                    b.affinityTo(a.id) <= -15
                            ? s("There is nothing to talk about.", "Not now. Not ever, if I have a choice.", "You know exactly what you did.")
                            : s("I did not know there was anything to settle.", "Then say it plainly.", "If I wronged you, I would rather hear it than guess."),
                    s("Fine.", "Then we leave it there.", "This is not finished.", null)));
        } else if (a.mind.gratitudeTo(b.id) > 40
                && !Phrasing.usedWithin(sim, "thanks said " + a.id + " to " + b.id, 90L * 1440)) {
            subjects.add(new Subject("warm", 1.5,
                    s("I have not forgotten what you did for me.", "I never thanked you properly.", "I owe you. I know I do."),
                    byTone(tone,
                            s("You would have done the same.", "It was nothing."),
                            s("Then stop bringing it up.", "I am keeping a tab. It is getting long."),
                            s("We look after each other. What else is there?", "It was the one decent thing I have done here."),
                            s("Forget it.", "It was nothing.")),
                    s("It was not nothing.", "All the same. Thank you.", null)));
        }

        // ---- grief changes people for weeks --------------------------
        Person bMourns = Realism.mourned(sim, b);
        if (bMourns != null && close && bMourns.ageYears < 13) {
            String c = bMourns.firstName;
            subjects.add(new Subject("warm", 3.2,
                    s("You do not have to work today.", "Come and sit. You have not sat down since " + c + "."),
                    tone == 3 ? s("Leave me alone.", "Do not tell me how to grieve.")
                              : s("If I stop, I think about it.", "I do not know what to do with my hands.", "I keep reaching for " + c + "."),
                    s("Then I will work beside you.", "I am here. That is all.", null)));
        } else if (bMourns != null && close) {
            String c = bMourns.firstName;
            subjects.add(new Subject("warm", 3.2,
                    s("You have not been yourself since " + c + ".", "You do not have to work today. Not after " + c + ".",
                            "Come and eat something. " + c + " would want you to."),
                    byTone(tone,
                            s("No. I have not. I do not know how to be.", "I keep thinking I hear " + c + ". Then I remember."),
                            s(c + " would tell me to stop sulking and fetch the water. I can hear it.", "I am terrible company. " + c + " always said so."),
                            s("I do not see the point of any of it without " + c + ".", "Leave me be. Please."),
                            s("What do you expect?", "Do not tell me how to grieve.")),
                    s("Take the time you need. We will cover your share.", "I am here. That is all I wanted to say.", null)));
        }
        Person aMourns = Realism.mourned(sim, a);
        if (aMourns != null && close && aMourns.ageYears >= 13) {
            String c = aMourns.firstName;
            subjects.add(new Subject("warm", 2.6,
                    s("I cannot stop thinking about " + c + ".", "I went to the grave again today.",
                            "I should have done more for " + c + "."),
                    byTone(tone,
                            s("I know. Sit with me a while.", "You did everything anyone could."),
                            s(c + " would have laughed at the pair of us.", "You did more than " + c + " would ever admit."),
                            s("We all should have. It would not have changed anything.", "I do not have anything comforting to say. I wish I did."),
                            s("We all lost " + c + ".", "There was nothing to be done.")),
                    s("Thank you for not telling me it gets easier.", null)));
        }

        // ---- what has passed between them ----------------------------
        String you = sharedHistory(sim, a, b);
        if (you != null) {
            if (historyGood) {
                subjects.add(new Subject("warm", 1.0,
                        s(you + " I have not forgotten it.", you + " I think about that more than you know.", you + " I never said what it meant."),
                        byTone(tone,
                                s("I would do it again.", "You would have done the same for me."),
                                s("I was hoping you had forgotten. I must have looked ridiculous.", "Do not tell the others. I have a reputation."),
                                s("It was the least I could do. It is all any of us can do.", "It was one good day. I hold on to it too."),
                                s("Do not make it into something.", "It was nothing.")),
                        s("It mattered. That is all.", null)));
            } else {
                subjects.add(new Subject("terse", 2.4,
                        s(you + " I have not forgotten that.", you + " Did you think I had not noticed?", you + " I want to hear you say why."),
                        b.affinityTo(a.id) <= -15
                                ? s("Are we still on that?", "I am not going to apologise for surviving.", "You have done worse.")
                                : s("I know. I have no excuse.", "I was not thinking. I am sorry.", "You are right. I have been ashamed of it since."),
                        s("That is all I wanted to hear.", "Sorry does not fill a stomach.", "We will see.", null)));
            }
        }

        // ---- who does the work ---------------------------------------
        Person idle = Realism.shirker(sim);
        if (idle != null && Realism.ableBodied(sim, a) && a.id != idle.id) {
            java.util.Map<Integer, Integer> work = Realism.contributions(sim);
            if (work.getOrDefault(a.id, 0) >= 3) {
                String c = idle.firstName;
                if (b.id == idle.id) {
                    subjects.add(new Subject("terse", 2.6,
                            s("When did you last bring anything back?", "The rest of us are carrying you. You know that.",
                                    "I have been out every day this week. Where have you been?"),
                            byTone(tone,
                                    s("I have not been pulling my weight. I know.", "You are right. I will come out tomorrow."),
                                    s("I am pacing myself.", "Someone has to keep the camp company."),
                                    s("I cannot make myself get up. I am sorry.", "What is the point? It is never enough anyway."),
                                    s("I do my share. Count again.", "Who made you the foreman?")),
                            s("Then come out with me in the morning.", "That is not an answer.", null)));
                } else {
                    subjects.add(new Subject("work", 1.8,
                            s("Have you seen " + c + " lift a finger this week?", "I am tired of carrying " + c + ".",
                                    c + " eats the same as the rest of us and does half the work."),
                            byTone(tone,
                                    s("No. I have been counting too.", "I noticed. I did not want to be the one to say it."),
                                    s(c + " is supervising. Someone has to.", c + " is saving their strength for a crisis. This is not one, apparently."),
                                    s("Does it matter? We all end up the same.", "Maybe " + c + " has just given up. I understand it."),
                                    s("Take it up with " + c + ", not me.", "Not my business.")),
                            s("Someone should say something.", "I will say it myself, then.", null)));
                }
            }
        }

        // ---- working side by side -----------------------------------
        if (a.activity == b.activity) {
            switch (a.activity) {
                case FISH:
                    subjects.add(new Subject("work", 1.2,
                            s("Anything biting?", "Any luck on your side?"),
                            byTone(tone, s("Not yet. They can see us coming.", "A nibble. Nothing I could keep."),
                                    s("They are laughing at us. I can hear it.", "I have fed three of them my bait."),
                                    s("Nothing. There is never anything.", "I do not know why I bother."),
                                    s("Watch your own line.", "No.")),
                            s("Try further along the rocks.", "Give it time.", null)));
                    break;
                case FORAGE:
                    subjects.add(new Subject("work", 1.2,
                            s("Is that side picked clean?", "Find anything over there?"),
                            byTone(tone, s("Near enough. Try further in.", "A little. Not as much as last week."),
                                    s("Leaves. An impressive variety of leaves.", "Plenty, if you eat bark."),
                                    s("There is less every time we come.", "We are stripping this place bare."),
                                    s("Look for yourself.", "Not much.")),
                            s("We should leave some to grow back.", "Then we go deeper tomorrow.", null)));
                    break;
                case COLLECT_FIREWOOD:
                    subjects.add(new Subject("work", 1.0,
                            s("Is any of this dry?", "How much more do we need?"),
                            byTone(tone, s("The wood under the big trees, maybe.", "One more armful each should do it."),
                                    s("Dry? I have forgotten what the word means.", "Enough to burn the island down, apparently."),
                                    s("It is all damp. It is always damp.", "It never lasts. We burn it as fast as we carry it."),
                                    s("Carry what you have.", "Enough.")),
                            s("Stack it off the ground this time.", null)));
                    break;
                case BUILD_SHELTER:
                    subjects.add(new Subject("work", 1.0,
                            s("Hold that end while I tie it.", "Does that look straight to you?"),
                            byTone(tone, s("Got it. Go.", "Near enough. It only has to keep the rain off."),
                                    s("Straight as anything else on this island.", "Holding. Do not sneeze."),
                                    s("It will come down in the next storm anyway.", "Does it matter?"),
                                    s("Just tie it.", "It is fine.")),
                            s("That should hold.", null)));
                    break;
                default: break;
            }
        }

        if (subjects.isEmpty()) return null;
        // Weighted pick, then scan for an exchange whose lines are all rested.
        for (int tries = 0; tries < 6; tries++) {
            double total = 0;
            for (Subject sub : subjects) total += sub.weight;
            double roll = sim.aliveRng.nextDouble() * total;
            Subject pick = subjects.get(subjects.size() - 1);
            for (Subject sub : subjects) { roll -= sub.weight; if (roll <= 0) { pick = sub; break; } }
            String opener = fresh(sim, pick.openers);
            String reply = fresh(sim, pick.replies);
            if (opener == null || reply == null) { subjects.remove(pick); if (subjects.isEmpty()) return null; continue; }
            String closer = pick.closers[sim.aliveRng.nextInt(pick.closers.length)];
            if (closer != null && Phrasing.usedWithin(sim, closer, QUIET_MINUTES)) closer = null;
            lastTopic = pick.topic;
            if (you != null && historyMemory != null && opener.startsWith(you)) {
                historyMemory.retellCount += SAID_TO_FACE;
                Phrasing.markUsed(sim, "history " + a.id + " to " + b.id);
                Phrasing.markUsed(sim, "history " + a.id + " to " + b.id + " " + Math.abs(historyMemory.text.hashCode()));
            }
            if (opener.equals("I have not forgotten what you did for me.") || opener.equals("I never thanked you properly.")
                    || opener.equals("I owe you. I know I do.")) {
                Phrasing.markUsed(sim, "thanks said " + a.id + " to " + b.id);
            }
            return closer == null ? new String[]{opener, reply} : new String[]{opener, reply, closer};
        }
        return null;
    }

    /** One line from the set that nobody has said in the quiet window, or null. */
    private static String fresh(Sim sim, String[] lines) {
        int start = sim.aliveRng.nextInt(lines.length);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[(start + i) % lines.length];
            if (l != null && !Phrasing.usedWithin(sim, l, QUIET_MINUTES)) return l;
        }
        return null;
    }
}

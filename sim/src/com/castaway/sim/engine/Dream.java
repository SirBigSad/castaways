package com.castaway.sim.engine;

/**
 * Dreams at night (v1.4 consciousness, audit gap H16).
 *
 * <p>When people sleep, they dream — and the dream comes from what the day
 * left in them: a recent death, homesickness, the baby, fear, or a good day
 * by a lit fire. A dream is first-person text, logged with category
 * {@link EventLog#DREAM} (rendered italic, like a thought), and it shifts
 * mood and will to live by the time the dreamer wakes: a nightmare costs a
 * little hope, a good dream gives a little back.
 *
 * <p>Dreams live in the log only — no new per-person storage, so v1.3.0
 * saves need no migration: the person page reads its Dreams section
 * straight from the log. All dream randomness flows through
 * {@link Sim#dreamRng}, the v1.4 consciousness stream, never the world
 * RNG and never the thought RNG, so dreams never re-roll the world's
 * luck or another person's thoughts.
 */
public final class Dream {

    private Dream() {}

    /** Kinds of dream. */
    public static final String NIGHTMARE = "nightmare";
    public static final String GOOD = "dream";

    /** Per-sleeping-hour chance a dream surfaces (cooldown-gated below).
     *  About one dream every other night per sleeper — dreams should be
     *  a regular part of the night, not a nightly bulletin. */
    private static final double DREAM_CHANCE_PER_HOUR = 0.12;
    /** Sim-minutes after a dream before the next one can come. */
    private static final long DREAM_COOLDOWN_MINUTES = 20 * 60;

    /** One dream: when, who, what kind, and what it did to the dreamer. */
    public static final class Record {
        public final long minute;
        public final int personId;
        public final String kind;
        public final String text;
        public final double moodDelta;
        public final double willDelta;

        public Record(long minute, int personId, String kind, String text,
                      double moodDelta, double willDelta) {
            this.minute = minute;
            this.personId = personId;
            this.kind = kind == null ? GOOD : kind;
            this.text = text == null ? "" : text;
            this.moodDelta = moodDelta;
            this.willDelta = willDelta;
        }
    }

    /**
     * Hourly check, called from {@link Sim#hourly()} for each living adult.
     * Only sleeping people dream, only at night, and only once the
     * per-person dream cooldown has passed.
     */
    public static void maybeDream(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        if (!sim.isNight()) return;
        if (p.activity != Types.Activity.SLEEP) return;
        Mind m = p.mind;
        long now = sim.elapsedMinutes;
        if (now - lastDreamMinute(m) < DREAM_COOLDOWN_MINUTES) return;
        if (!sim.dreamRng.chance(DREAM_CHANCE_PER_HOUR)) return;
        Record d = generate(sim, p);
        // v1.8.12 W8: the dream pick is pickLogOrNull — when the whole
        // pool was used within 7 days the pick is null (the dream is
        // skipped, no deltas, no log) rather than a repeated dream.
        // The Record constructor normalises null text to "" (line 49),
        // so the guard must test isEmpty too — a null pick that slips
        // through logs as a bare detail tail (" It was after dark.")
        // whose base is empty, and the probe counts every one.
        if (d == null || d.text == null || d.text.isEmpty()) return;
        m.lastTriggerMinute.put("dream", now);
        m.mood = Mind.clamp(m.mood + d.moodDelta);
        m.willToLive = Mind.clamp(m.willToLive + d.willDelta);
        if (NIGHTMARE.equals(d.kind)) {
            m.fear = Mind.clamp(m.fear + 2);
            // v1.4 integration: a nightmare is the night-fear event the
            // conflicts that track it (Maya, Grace, Sophie) move on.
            sim.relationships.noteConflictEvent(sim, p, "night-fear");
        } else m.hope = Mind.clamp(m.hope + 2);
        sim.log(now, EventLog.DREAM, p.id, d.text);
    }

    private static long lastDreamMinute(Mind m) {
        Long v = m.lastTriggerMinute.get("dream");
        return v == null ? -100000 : v;
    }

    /** Build one dream from the dreamer's state, memories and recent days. */
    private static Record generate(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        Mind m = p.mind;
        // A death in the last day haunts the night.
        EventLog.Entry death = recentEntry(sim, now, 24 * 60, EventLog.DEATH);
        if (death != null && m.grief > 30) {
            Person dead = sim.getPerson(death.personId);
            String name = dead == null ? "them" : dead.firstName;
            // v1.6.2 uniqueness: the dead person gets their own pronouns,
            // never a bare "them"/"they" for one named person.
            String he = dead == null ? "they" : Phrasing.subj(dead);
            String him = dead == null ? "them" : Phrasing.obj(dead);
            return new Record(now, p.id, NIGHTMARE, pick(sim, new String[]{
                "I dreamt " + name + " was still here, sitting by the fire like always. Then I woke up and the fire was cold.",
                "In the dream " + name + " kept calling my name from the jungle and I couldn't find " + him + ". I woke up with my heart hammering.",
                "I dreamt we buried " + name + " and then " + he + " sat up and asked why we were all crying. I couldn't answer. Then I woke up.",
                "I dreamt " + name + " was standing at the water's edge, waving, and the waves kept coming in between us. I could not reach " + him + ".",
                "I dreamt " + name + " laughed at one of my jokes, the way " + he + " used to, and then the dream ended and the laughing stopped."}),
                    -3, -0.5);
        }
        // v1.8.12 W3 (audit-1 gap 13): the night processes what the day
        // did — the most vivid recent SURVIVAL/FEAR memory reaches the
        // dream. A broken shin, a near-drowning, a rescue: the dreamer
        // relives it, or is saved in it again. The death-in-24h trigger
        // above still comes first; pregnancy still comes after this
        // only when no vivid injury memory is pressing.
        Record injuryDream = injuryMemoryDream(sim, p);
        if (injuryDream != null) return injuryDream;
        // The baby, for Hannah — and for a new mother after the birth.
        if (p.pregnant || p.babyId >= 0) {
            return new Record(now, p.id, GOOD, pick(sim, new String[]{
                "I dreamt of the baby. It was small and warm and it was laughing, and for a little while nothing else existed.",
                "I dreamt I was holding the baby and the sea was calm and the whole island was quiet, like it was holding its breath for us.",
                "I dreamt the baby was born and everyone was there, smiling, and nobody was afraid. I woke up and wished it was true already.",
                "I dreamt the baby had my eyes and the sea had my voice, and we sang it to sleep with the waves.",
                "I dreamt I counted the baby's fingers and toes, one by one, and every one of them was perfect.",
                "I dreamt the baby took its first steps on the sand, and the whole camp cheered, and the sea cheered too.",
                "I dreamt I was singing the baby to sleep and the whole island went quiet to listen.",
                "I dreamt the baby was laughing at the gulls, and the gulls were laughing back, and none of it made sense, and it was perfect."}),
                    4, 0.5);
        }
        // Homesickness dreams of home.
        if (m.homesickness > 70) {
            return new Record(now, p.id, GOOD, pick(sim, homePool(p)), 4, 0.5);
        }
        // Low will brings nightmares: falling, drowning, being lost.
        if (m.willToLive < 35) {
            return new Record(now, p.id, NIGHTMARE, pick(sim, new String[]{
                "I dreamt I was falling and there was nothing to hold on to. I woke up before I hit the ground, but my hands were still reaching.",
                "I dreamt the sea came up over the beach and took everything — the fire, the shelter, all of us — and I just stood there watching it.",
                "I dreamt I was walking the island and every path led back to the same beach, and the boat was never there, and it was never going to be.",
                "I dreamt the fire went out and nobody noticed until the dark closed in around us.",
                "I dreamt I was shouting for help and my voice came out as a whisper, and nobody turned around.",
                "I dreamt the island was empty and I was the only one left, calling names that no longer answered.",
                "I dreamt I was lost in the jungle and every tree looked the same, and the path behind me had vanished.",
                "I dreamt the boat came and left without me, and I ran along the beach shouting, and it did not turn back."}),
                    -3, -0.5);
        }
        // A good day by a lit fire brings a good dream.
        if (sim.island.fireLit && m.hope > 70 && p.body.hunger > 60) {
            return new Record(now, p.id, GOOD, pick(sim, new String[]{
                "I dreamt the fire never went out. It just burned and burned and we all sat around it, warm, and nobody was hungry.",
                "I dreamt of a feast — a real table, real plates, everyone laughing. I woke up smiling, which hasn't happened in a while.",
                "I dreamt we built a house. A real one, with walls and a roof that didn't leak. It felt possible, in the dream.",
                "I dreamt the whole island smelled like baking bread, and I woke up almost believing it.",
                "I dreamt we were all dancing around the fire, badly and happily, and nobody was watching the sea for once.",
                "I dreamt the rain collector was full to the brim and the garden was green, and nobody was thirsty any more.",
                "I dreamt we were building a boat together, all of us, laughing, and the boat was beautiful.",
                "I dreamt of a morning when the fire was lit and the food was ready and nobody was afraid of anything."}),
                    4, 0.5);
        }
        // Otherwise: the island, the boat, the sea — the things on every mind.
        return new Record(now, p.id, GOOD, pick(sim, new String[]{
            "I dreamt a boat came around the point, slow and white, and everyone was shouting. I woke up before it reached the beach.",
            "I dreamt I could fly. I flew right over the jungle and out to sea, and the island got smaller and smaller behind me.",
            "I dreamt of rain — real rain, buckets of it, and I was standing under it with my mouth open, drinking it like it was the best thing in the world.",
            "I dreamt the island was talking to me. Not in words. Just the sound of the trees and the sea, saying: stay, stay, stay.",
            "I dreamt I found a door in the side of the hill, and behind it was my own kitchen, exactly as I left it.",
            "I dreamt the stars fell into the sea one by one, like rain in reverse, and the water lit up.",
            "I dreamt the jungle opened like a door and behind it was a road, and the road led home.",
            "I dreamt I was swimming in the cove and the water was warm and clear, and the fish swam with me, unafraid.",
            "I dreamt of a garden behind the shelter, full of things we planted, green and tall and ours.",
            "I dreamt the moon was so bright I could read by it, and I read a book I had forgotten I owned.",
            "I dreamt a dolphin followed our raft all the way home, and the sea was calm the whole way.",
            "I dreamt I woke up in my own bed, and for one whole minute I believed it, and it was the best minute in weeks."}),
                2, 0.25);
    }

    /** A dream from the most vivid recent SURVIVAL/FEAR memory, or
     *  null when nothing vivid enough is pressing. The memory must be
     *  recent (formed in the last 30 days, or undated) and still vivid
     *  (above 30). Classified by what the memory says: a broken leg or
     *  a fall, a near-drowning, a rescue — anything else fearful
     *  becomes a generic reliving nightmare, and a survived ordeal
     *  with a helper in it can also come back as a good dream of being
     *  saved. Draws only on dreamRng, through {@link #pick}. */
    private static Record injuryMemoryDream(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        Memory best = null;
        for (Memory m : p.mind.episodic) {
            if (!Memory.SURVIVAL.equals(m.kind) && !Memory.FEAR.equals(m.kind)) continue;
            if (m.minuteFormed >= 0 && now - m.minuteFormed > 30L * Sim.DAY_MINUTES) continue;
            if (m.vividness <= 30) continue;
            if (best == null || m.vividness > best.vividness) best = m;
        }
        if (best == null) return null;
        String text = best.text == null ? "" : best.text.toLowerCase(java.util.Locale.US);
        String helperName = null;
        if (!best.people.isEmpty()) {
            Person helper = sim.getPerson(best.people.get(0));
            if (helper != null && helper.alive && helper.id != p.id) helperName = helper.firstName;
        }
        if (text.contains("shin") || text.contains("broke") || text.contains("fracture")
                || text.contains("ankle") || text.contains("leg")) {
            return new Record(now, p.id, NIGHTMARE, pick(sim, new String[]{
                "I dreamt my shin broke again, right there on the rocks, and I heard the crack before I felt it. I woke up holding my leg.",
                "I dreamt I was falling and my leg gave way underneath me, and the ground came up hard. I woke up before I hit it, sweating.",
                "I dreamt I tried to stand and my leg would not hold me, and everyone was walking away down the beach without me.",
                "I dreamt the break was healing wrong, the bone grinding every time I moved. I woke up and had to feel it to believe it was still straight.",
                "I dreamt I was running from something and my shin snapped, and I could only crawl. I woke up with my hands in fists.",
                "I dreamt my leg was made of glass and every step might shatter it, and I stood still for hours, afraid to move.",
                "I dreamt the splint came undone in the night and the bone moved, and I woke up checking it with shaking hands.",
                "I dreamt I was walking without pain, and then I remembered, and the pain came back all at once, and I woke up.",
                "I dreamt the break was a door that would not close, and the wind kept coming through it, cold and sharp.",
                "I dreamt I climbed the hill on my bad leg and it held, and I laughed out loud in my sleep, and woke up smiling.",
                "I dreamt my leg healed overnight, whole and strong, and I ran down the beach, and the sand was soft under my feet.",
                "I dreamt the bone was knitting itself back together, slow as a tide, and I could almost hear it working.",
                "I dreamt my leg was a log that would not bend, and I carried it like firewood, and it was heavy.",
                "I dreamt the doctor from home looked at my leg and shook his head, and I woke up before he could speak.",
                "I dreamt I was dancing on my bad leg, light as air, and the music was beautiful, and then I woke up.",
                "I dreamt the fracture was a crack in a plate, and I kept trying to glue it, and the glue would not hold."}),
                    -3, -0.5);
        }
        if (text.contains("drown") || text.contains("wave") || text.contains("under") || text.contains("surf")) {
            return new Record(now, p.id, NIGHTMARE, pick(sim, new String[]{
                "I dreamt the wave took me again and dragged me under, and the water was dark and full of sand. I woke up coughing.",
                "I dreamt I was under the water and could not tell which way was up, and my lungs were burning. I woke up gasping.",
                "I dreamt the sea came for me in the night and pulled me off my feet. I woke up with my heart hammering and my mouth dry.",
                "I dreamt I was sinking, slow and quiet, and nobody on the beach could see me. I woke up before I went under for good.",
                "I dreamt the water closed over my head and the world went green and silent, and I woke up reaching for air.",
                "I dreamt I was treading water for hours and the shore kept moving further away, and my arms gave out one by one.",
                "I dreamt a wave picked me up like a leaf and threw me down, and the sand was in my mouth, and I woke up spitting.",
                "I dreamt I could breathe underwater, and it was peaceful down there, and then I remembered I could not, and I woke up gasping."}),
                    -3, -0.5);
        }
        if (helperName != null && (text.contains("carried") || text.contains("helped")
                || text.contains("hauled") || text.contains("rescued") || text.contains("saved"))) {
            return new Record(now, p.id, GOOD, pick(sim, new String[]{
                "I dreamt " + helperName + " was carrying me again, and I was not afraid this time. I woke up and the leg still hurt, but the fear was gone.",
                "I dreamt " + helperName + " found me where I had fallen, and stayed, and I knew I was going to be all right.",
                "I dreamt of being pulled out of the water and up onto the sand, and " + helperName + " was there, and the sun was warm.",
                "I dreamt " + helperName + " sat with me while I hurt, and said nothing much, and that was enough.",
                "I dreamt " + helperName + " was holding my hand while I slept, and the pain was far away, like a sound from another camp.",
                "I dreamt " + helperName + " taught me to walk again, one slow step at a time, and I was not afraid of falling.",
                "I dreamt " + helperName + " brought me water when I could not get up, and the water was cold, and it was the best thing in the world.",
                "I dreamt " + helperName + " was telling me a story to keep me awake, and the story had no ending, and I did not want it to end."}),
                    4, 0.5);
        }
        return new Record(now, p.id, NIGHTMARE, pick(sim, new String[]{
            "I dreamt it happened again, exactly as it happened, and I could not change a single thing about it.",
            "I dreamt I was back there, in the worst of it, and my body remembered before my mind did. I woke up shaking.",
            "I dreamt the worst day came back for me in the night, and I had to live through it all over again.",
            "I dreamt the same moment over and over, like a wave that would not break, until I woke up.",
            "I dreamt I was there again, and I knew what was coming, and I still could not stop it.",
            "I dreamt the worst of it came back wearing a different face, and I did not recognise it until it was too late."}),
                -3, -0.5);
    }

    private static String[] homePool(Person p) {
        switch (p.firstName) {
            case "Rosa": return new String[]{
                "I dreamt I was home, in my kitchen, and my kids were arguing about whose turn it was to do the dishes. I woke up and the quiet here felt enormous.",
                "I dreamt I was cutting someone's hair and they were telling me about their week, like everything was normal. I didn't want to wake up.",
                "I dreamt my kids were fighting over the last piece of cake, and I was laughing, and the kitchen smelled like Sunday.",
                "I dreamt I was braiding my daughter's hair before school, and the morning was ordinary, and ordinary was everything.",
                "I dreamt of the smell of my own kitchen in the morning, coffee and toast, and I woke up hungry for home.",
                "I dreamt my kids were calling my name from the next room, and I answered, and they were really there."};
            case "Maya": return new String[]{
                "I dreamt my phone was charged. I was scrolling and scrolling and nothing mattered. I woke up and my hand was still reaching for it.",
                "I dreamt I was in my own bed, under my own blanket, and someone was making breakfast downstairs. I could smell it.",
                "I dreamt I was at a drive-through, ordering fries, and the person at the window knew my name.",
                "I dreamt I was texting my friends and they were all answering, fast, like nothing had ever happened.",
                "I dreamt I was in my room with the music on, doing nothing, and it was the best nothing in the world.",
                "I dreamt I was showing my friends a photo of the beach, and they were jealous, and I was proud."};
            case "Frank": return new String[]{
                "I dreamt I was at my kitchen table with the crossword, and my wife was telling me I was doing it wrong. I woke up laughing, then I wasn't.",
                "I dreamt I was back in my office, adding up a column of numbers that never came out right, and my wife kept bringing me coffee I never drank.",
                "I dreamt of our garden, the one I never had time to keep up, and I was weeding it slowly, in the sun, with nowhere else to be.",
                "I dreamt I was mowing a lawn that went on forever, in straight lines, and it was the most peaceful thing in the world.",
                "I dreamt I was sitting on my own porch at dusk, with a glass of something cold, and the evening was long and kind.",
                "I dreamt my wife was telling me a story I had heard a hundred times, and I was glad to hear it one more time."};
            case "Hannah": return new String[]{
                "I dreamt I was in my classroom and all my kids were there, waving at me. I woke up and missed them so much it hurt to breathe.",
                "I dreamt I was reading a story to my class and they were all laughing at the funny voices, and the baby was kicking along like it was laughing too.",
                "I dreamt of my own classroom after school, quiet, the sun coming through the windows, and I was putting the chairs up on the desks like it was any other Friday.",
                "I dreamt the school bell rang and all my kids ran out into the sunshine, and I was not worried about a single one of them.",
                "I dreamt I was grading papers at my kitchen table, red pen in hand, and the baby was asleep, and the house was quiet.",
                "I dreamt my students were drawing pictures of the island, and one of them drew me, and I was smiling in the picture."};
            default: return new String[]{
                "I dreamt I was home. Just home. Nothing special happened, and that was the whole point.",
                "I dreamt of my own bed and my own front door, and waking up here felt like the dream was the real thing and this was the nightmare.",
                "I dreamt I was doing something ordinary — washing dishes, folding laundry — and it felt like a holiday.",
                "I dreamt someone called my name from the next room, and I answered before I remembered where I was.",
                "I dreamt I was walking my own street in the evening, and every house was lit up, and I knew them all.",
                "I dreamt of a shower, hot and long, with water that never ran cold, and I stood under it until I woke up."};
        }
    }

    private static String pick(Sim sim, String[] pool) {
        // v1.6.2 uniqueness: one dreamRng draw, then scan for a dream
        // not yet used in this save. v1.8.12 W8: dreams are logged
        // lines, so they pick through pickLogOrNull (rolling 7-day
        // base retirement — the forever gate would exhaust a hot dream
        // pool and force base repeats; the log choke still guarantees
        // the stored line is never verbatim). Null when the whole pool
        // was used within 7 days — the dream is skipped (maybeDream
        // returns), the voice stays quiet rather than repeating.
        return Phrasing.pickLogOrNull(sim, sim.dreamRng, pool);
    }

    /** Latest log entry of a category inside the window, or null. */
    private static EventLog.Entry recentEntry(Sim sim, long now, long window, String category) {
        java.util.List<EventLog.Entry> entries = sim.log.entries();
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.minute < now - window) break;
            if (category.equals(e.category)) return e;
        }
        return null;
    }
}

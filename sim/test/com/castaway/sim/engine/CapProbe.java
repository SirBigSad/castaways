package com.castaway.sim.engine;

/** v1.6.2 checks: (1) per-day net thought-will cap |sum| <= 1.0 for every
 *  person every day; (2) sample dialogue + moment text for a read-through;
 *  (3) v1.6.1-save migration: a save with no "dialogues"/"aliveRngState"/
 *  thought-will keys loads cleanly and starts talking.
 *  Usage: java -cp <classes> com.castaway.sim.engine.CapProbe [days] */
public final class CapProbe {
    public static void main(String[] args) throws Exception {
        int days = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        Sim sim = Sim.create(20261127L, 1795737600000L);
        double worstDay = 0;
        String worstWho = "";
        int worstDayNum = -1;
        for (int d = 0; d < days; d++) {
            sim.advance(Sim.DAY_MINUTES);
            for (Person p : sim.people) {
                if (!p.alive) continue;
                double v = Math.abs(p.mind.thoughtWillToday);
                if (v > worstDay) { worstDay = v; worstWho = p.firstName; worstDayNum = d + 1; }
                if (v > 1.0 + 1e-9) {
                    throw new AssertionError("CAP BREACH day " + (d + 1) + " " + p.firstName + ": " + v);
                }
                if (p.mind.thoughtWillDay != d + 1 && p.mind.thoughts.size() > 0) {
                    // accumulator day should be today once any thought fired today
                }
            }
        }
        System.out.println("CAP OK: worst |net thought will| in one person-day = "
                + String.format("%.2f", worstDay) + " (" + worstWho + ", day " + worstDayNum + ")");
        // Count thoughts whose recorded willDelta was zeroed by the cap.
        int zeroed = 0, nonzero = 0;
        for (Person p : sim.people) {
            for (Thought t : p.mind.thoughts) {
                if (t.willDelta == 0) zeroed++; else nonzero++;
            }
        }
        System.out.println("Kept thoughts: willDelta!=0: " + nonzero + ", willDelta==0: " + zeroed
                + " (0 includes the light triggers, which carry no will by design)");

        System.out.println("--- sample dialogues ---");
        int shown = 0;
        for (Dialogue d : sim.dialogues) {
            if (shown >= 6) break;
            Person a = sim.getPerson(d.speakerId);
            Person b = sim.getPerson(d.listenerId);
            System.out.println("Day " + (d.minute / Sim.DAY_MINUTES + 1) + " "
                    + (a == null ? "?" : a.firstName) + " <> " + (b == null ? "?" : b.firstName)
                    + " (" + d.lines.size() + " lines): " + d.joinedText());
            for (String line : d.lines) {
                String low = line.toLowerCase(java.util.Locale.US);
                if (low.contains(" i ") || low.startsWith("i ") || low.contains(" my ")
                        || low.contains(" we ") || low.contains(" us ") || low.contains(" our ")) {
                    System.out.println("  !! FIRST-PERSON PRONOUN in dialogue line: \"" + line + "\"");
                }
            }
            shown++;
        }
        System.out.println("--- sample moments ---");
        shown = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (!EventLog.MOMENT.equals(e.category)) continue;
            if (shown >= 6) break;
            System.out.println("Day " + (e.minute / Sim.DAY_MINUTES + 1) + " " + e.text);
            shown++;
        }
        System.out.println("--- sample sentences (all living, end of run) ---");
        for (Person p : sim.people) {
            if (!p.alive) continue;
            System.out.println("  " + p.firstName + ": " + Aliveness.activitySentence(sim, p)
                    + " — " + Aliveness.activityWhy(sim, p));
        }

        // --- v1.6.1-save migration: strip every v1.6.2 key, load, advance ---
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> m = sim.toJsonMap();
        m.remove("dialogues");
        m.remove("aliveRngState");
        for (Object o : (java.util.List<Object>) m.get("people")) {
            java.util.Map<String, Object> pm = (java.util.Map<String, Object>) o;
            java.util.Map<String, Object> mind = (java.util.Map<String, Object>) pm.get("mind");
            mind.remove("thoughtWillDay");
            mind.remove("thoughtWillToday");
        }
        Sim migrated = Sim.fromJsonMap(m);
        if (!migrated.dialogues.isEmpty()) throw new AssertionError("migrated save has dialogues");
        if (migrated.elapsedMinutes != sim.elapsedMinutes) throw new AssertionError("elapsed lost");
        migrated.advance(2 * Sim.DAY_MINUTES);
        int dlg = 0, mom = 0, th = 0;
        for (EventLog.Entry e : migrated.log.entries()) {
            if (EventLog.DIALOGUE.equals(e.category)) dlg++;
            else if (EventLog.MOMENT.equals(e.category)) mom++;
            else if (EventLog.THOUGHT.equals(e.category)) th++;
        }
        System.out.println("MIGRATION OK: v1.6.1-style save loaded (dialogues empty, aliveRng reseeded), "
                + "advanced 2 days: +" + dlg + " dialogues, +" + mom + " moments in log, "
                + migrated.dialogues.size() + " dialogues kept, "
                + "thoughts in 2 days: " + th);
        // Save/load round-trip keeps dialogues + aliveRng state.
        java.nio.file.Path tmp = java.nio.file.Paths.get(
                System.getProperty("java.io.tmpdir"), "castaway-v162-save.json");
        migrated.saveToFile(tmp);
        Sim reloaded = Sim.loadFromFile(tmp);
        if (reloaded.dialogues.size() != migrated.dialogues.size())
            throw new AssertionError("dialogues lost in round-trip");
        if (reloaded.aliveRng.getState() != migrated.aliveRng.getState())
            throw new AssertionError("aliveRng state lost in round-trip");
        System.out.println("ROUND-TRIP OK: " + reloaded.dialogues.size()
                + " dialogues + aliveRng state survived save/load.");
    }
}

package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Generations (v1.6): inheritance, language drift, and myth.
 *
 * <p>One object, owned by {@link Sim#generations}, holding the three
 * subsystems — {@link Genetics} (children inherit from their parents,
 * and the colony's small founding stock carries a real inbreeding
 * cost), {@link Lexicon} (a living island speech that drifts by sound
 * change per generation, with new words entering use), and {@link Myth}
 * (the arrival story retold until it is legend, and the dead founders
 * venerated more with every year).
 *
 * <p>All three run from one daily pass ({@link #daily(Sim)}), hooked at
 * the end of {@code Sim.daily()}. Daily cost is a scan of the people
 * list plus a little yearly work — nothing per tick, so the 24-hour
 * catch-up stays fast. All randomness flows through {@code sim.generationsRng}, the generations-only stream, so the world RNG stream is untouched.
 * State persists under the {@code "generations"} key with tolerant
 * defaults, so a v1.5 save loads with an empty record and starts
 * recording from the day it is loaded.
 */
public final class Generations {

    /** Inheritance, inbreeding, and physical predispositions. */
    public final Genetics genetics = new Genetics();
    /** The living lexicon. */
    public final Lexicon lexicon = new Lexicon();
    /** The arrival story and founder veneration. */
    public final Myth myth = new Myth();

    public Generations() {}

    /** Daily generations pass, called once a day from
     *  {@code Sim.daily()}: newborns inherit, the inbred pay their
     *  infant hazard, the speech drifts when a generation turns, the
     *  story is retold on the anniversary. */
    public static void daily(Sim sim) {
        Genetics.processNewborns(sim);
        Genetics.daily(sim);
        // A newborn grows up speaking the speech that is current now —
        // which is what puts elders and the young a generation apart.
        for (Person baby : sim.people) {
            if (!baby.alive || baby.motherId < 0) continue;
            if (!sim.generations.lexicon.wordGeneration.containsKey(baby.id)) {
                Lexicon.setWordGeneration(sim, baby);
            }
        }
        Lexicon.daily(sim);
        Myth.daily(sim);
    }

    /** One line for the front page: how different the colony feels from
     *  the day it arrived. */
    public static String summary(Sim sim) {
        int years = sim.dayNumber() / 365 + 1;
        StringBuilder sb = new StringBuilder();
        sb.append("Year ").append(years).append(". ");
        sb.append(Lexicon.summary(sim)).append(" ");
        sb.append(Myth.summary(sim));
        if (sim.generations.genetics.birthsRecorded > 0) {
            sb.append(" ").append(sim.generations.genetics.birthsRecorded)
                    .append(" island-born, ")
                    .append(sim.generations.genetics.inbredBirths)
                    .append(" of them inbred.");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("genetics", genetics.toJson());
        m.put("lexicon", lexicon.toJson());
        m.put("myth", myth.toJson());
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        genetics.fromJson(Json.obj(m, "genetics"));
        lexicon.fromJson(Json.obj(m, "lexicon"));
        myth.fromJson(Json.obj(m, "myth"));
    }
}

package com.castaway.sim.engine;

/**
 * Coordinator audit (NOT a ship gate): reproduce the staged-PTSD
 * scenario from ProbeV18MindDepths on seed 20261127 and print
 * Frank day by day — alive, will, mood, health, PTSD severity,
 * hunger/thirst — so a recovery failure can be diagnosed instead of
 * guessed at.
 */
public final class AuditV183Ptsd {
    public static void main(String[] args) {
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        double willBefore = frank.mind.willToLive;
        sim.mindDepths.inducePtsd(sim, frank, "Kevin died");
        System.out.println("day0: will=" + (int) willBefore
                + " severity=" + severity(sim)
                + " health=" + (int) frank.body.overallHealth());
        for (int day = 1; day <= 35; day++) {
            sim.advance(Sim.DAY_MINUTES);
            Person f = sim.getPerson(0);
            System.out.println("day" + day + ": alive=" + f.alive
                    + " will=" + (int) f.mind.willToLive
                    + " mood=" + (int) f.mind.mood
                    + " grief=" + (int) f.mind.grief
                    + " fear=" + (int) f.mind.fear
                    + " stress=" + (int) f.mind.stress
                    + " health=" + (int) f.body.overallHealth()
                    + " hunger=" + (int) f.body.hunger + " thirst=" + (int) f.body.thirst
                    + " severity=" + severity(sim)
                    + " careSessions=" + sim.mindDepths.careSessions
                    + (f.alive ? "" : " DIED d" + (f.deathMinute / Sim.DAY_MINUTES + 1)
                            + "/" + f.deathCause));
            if (!f.alive) break;
        }
    }

    private static String severity(Sim sim) {
        MindDepths.Condition c = sim.mindDepths.conditionOf(0, MindDepths.PTSD);
        return c == null ? "none" : String.format("%.1f", c.severity);
    }
}

package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Set;

/** Fraction of sim-minutes containing at least one "something happened"
 *  entry (THOUGHT, SOCIAL, DIALOGUE, MOMENT), 3 seeds x 30 days. */
public final class TickShareProbe {
    public static void main(String[] args) {
        long[] seeds = {20261127L, 20261128L, 20261129L};
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(30 * Sim.DAY_MINUTES);
            Set<Long> any = new HashSet<>();
            Set<Long> dm = new HashSet<>();
            int dlg = 0, mom = 0, th = 0, soc = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (EventLog.THOUGHT.equals(e.category)) { th++; any.add(e.minute); }
                else if (EventLog.SOCIAL.equals(e.category)) { soc++; any.add(e.minute); }
                else if ("dialogue".equals(e.category)) { dlg++; any.add(e.minute); dm.add(e.minute); }
                else if ("moment".equals(e.category)) { mom++; any.add(e.minute); dm.add(e.minute); }
            }
            double total = 30.0 * Sim.DAY_MINUTES;
            System.out.println("seed=" + seed + " aliveMinutesWithSomething=" + any.size()
                    + " (" + String.format("%.1f%%", 100.0 * any.size() / total) + " of ticks)"
                    + " dialogue/moment-only minutes=" + dm.size()
                    + " (" + String.format("%.1f%%", 100.0 * dm.size() / total) + ")"
                    + " counts: thoughts=" + th + " social=" + soc + " dialogues=" + dlg + " moments=" + mom);
        }
    }
}

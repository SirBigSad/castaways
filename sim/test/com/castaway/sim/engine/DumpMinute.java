package com.castaway.sim.engine;

/** One-off diagnostic: dump every log entry at a given day+clock time. */
public final class DumpMinute {
    public static void main(String[] args) {
        long seed = Long.parseLong(args[0]);
        int day = Integer.parseInt(args[1]); // 1-based
        int clockMinute = Integer.parseInt(args[2]); // clock minute of day, 0..1439
        Sim sim = Sim.create(seed, 1795737600000L);
        sim.advance(day * Sim.DAY_MINUTES);
        long target = (long) (day - 1) * Sim.DAY_MINUTES + (clockMinute - Sim.START_HOUR * 60 + Sim.DAY_MINUTES) % Sim.DAY_MINUTES;
        System.out.println("target elapsed minute=" + target + " (day " + day + " clock "
                + String.format("%02d:%02d", clockMinute / 60, clockMinute % 60) + ")");
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.minute != target) continue;
            System.out.println("[" + e.category + "] p=" + e.personId + " " + e.text);
        }
        System.out.println("DUMP DONE");
    }
}

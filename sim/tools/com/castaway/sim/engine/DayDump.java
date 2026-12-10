package com.castaway.sim.engine;
import java.util.*;
/** Prints the full log for chosen days. args: seed day [day...] */
public final class DayDump {
    public static void main(String[] a) throws Exception {
        Sim sim = Sim.create(Long.parseLong(a[0]), 1795737600000L);
        int last = 0; Set<Integer> want = new HashSet<>();
        for (int i = 1; i < a.length; i++) { int d = Integer.parseInt(a[i]); want.add(d); last = Math.max(last, d); }
        int printed = 0;
        for (int d = 0; d <= last; d++) {
            sim.advance(Sim.DAY_MINUTES);
            if (!want.contains(d)) continue;
            System.out.println("===== DAY " + d);
            for (EventLog.Entry e : sim.log.between((long) d * Sim.DAY_MINUTES, (long) (d + 1) * Sim.DAY_MINUTES)) {
                long m = sim.hourOfMinute(e.minute) * 60L + sim.minuteOfMinute(e.minute);
                Person p = sim.getPerson(e.personId);
                System.out.printf("%02d:%02d [%s] %s%n", m / 60, m % 60, e.category, e.text);
            }
        }
    }
}

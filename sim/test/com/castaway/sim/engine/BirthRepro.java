package com.castaway.sim.engine;

/** Reproduce LifeCycleProbe part C's full run: forced Maya+Daniel
 *  conception, advance to due+2d with the probe's staging, then dump
 *  Maya's state and the BIRTH log lines. */
public final class BirthRepro {
    public static void main(String[] args) {
        Sim run = Sim.create(20261127L, 1795737600000L);
        run.advance(30 * Sim.DAY_MINUTES);
        Person m2 = run.getPerson(1);
        Person d2 = run.getPerson(5);
        m2.changeAffinity(5, 90);
        d2.changeAffinity(1, 90);
        m2.changeTrust(5, 50);
        d2.changeTrust(1, 50);
        m2.cycleStartMinute = run.elapsedMinutes - 12L * Sim.DAY_MINUTES;
        int tries = 0;
        while (!m2.pregnant && tries++ < 50) Fertility.maybeConceive(run, m2, d2);
        System.out.println("pregnant=" + m2.pregnant + " due day=" + (m2.dueMinute / Sim.DAY_MINUTES + 1)
                + " will=" + (int) m2.mind.willToLive);
        long due = m2.dueMinute;
        long remaining = (due - run.elapsedMinutes) + 2L * Sim.DAY_MINUTES;
        int minWill = 100;
        while (remaining > 0) {
            long step = Math.min(remaining, 30L * Sim.DAY_MINUTES);
            run.advance((int) step);
            remaining -= step;
            minWill = Math.min(minWill, (int) m2.mind.willToLive);
            if (m2.alive) {
                m2.body.conditions.removeIf(c -> c.type == Types.ConditionType.INFECTION
                        || c.type == Types.ConditionType.ILLNESS);
                run.disease.active.removeIf(i -> i.personId == m2.id);
                m2.body.hunger = Math.max(m2.body.hunger, 80);
                m2.body.thirst = Math.max(m2.body.thirst, 80);
                m2.body.sleep = Math.max(m2.body.sleep, 80);
            }
        }
        System.out.println("end: Maya alive=" + m2.alive + " pregnant=" + m2.pregnant
                + " dueMinute=" + m2.dueMinute + " will=" + (int) m2.mind.willToLive
                + " minWillDuringRun=" + minWill + " activity=" + m2.activity
                + " givenUpSince=" + m2.givenUpSinceMinute);
        System.out.println("people=" + run.people.size());
        for (Person p : run.people) {
            if (p.motherId == 1 || p.ageYears == 0) {
                System.out.println("  baby candidate: " + p.firstName + " motherId=" + p.motherId
                        + " alive=" + p.alive + " ageDays=" + p.ageDays);
            }
        }
        for (EventLog.Entry e : run.log.entries()) {
            if (EventLog.BIRTH.equals(e.category)) {
                System.out.println("  BIRTH day " + (e.minute / Sim.DAY_MINUTES + 1) + ": " + e.text);
            }
        }
        System.out.println("rngState=" + run.rng.getState());
    }
}

package com.castaway.sim.engine;

/**
 * v1.8.1 audit (coordinator-owned, NOT a ship gate): measure the TRUE
 * rate of the LifeCycleProbe part-B check — Hannah's baby alive AND
 * toddler AND 8+ milestones after 2 years — across 20 seeds, on the
 * tree it is compiled against. The probe only tries 3 seeds, so a
 * 0/3 can be a dice artifact; this audit says what the rate really
 * is. Mirrors the probe's check exactly (last person with
 * motherId == 2; toddler stage; bitCount(milestones) >= 8).
 * Audit-only, never shipped.
 */
public final class AuditV181Toddler {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) {
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L,
                1L, 2L, 3L, 4L, 5L, 6L, 8L, 9L, 10L, 11L};
        int pass = 0;
        int born = 0;
        int toddler8 = 0;
        for (long seed : seeds) {
            Sim run = Sim.create(seed, START_EPOCH);
            run.advance(2 * 365 * Sim.DAY_MINUTES);
            Person real = null;
            for (Person p : run.people) if (p.motherId == 2) real = p;
            if (real == null) {
                System.out.println("seed=" + seed + " baby=NOT-BORN");
                continue;
            }
            born++;
            int m = Integer.bitCount(real.milestones);
            String stage = Development.stageName(real);
            boolean t8 = Development.stageOf(real) == Development.Stage.TODDLER && m >= 8;
            if (t8) toddler8++;
            boolean ok = real.alive && t8;
            if (ok) pass++;
            System.out.println("seed=" + seed + " baby=" + real.firstName
                    + " age=" + real.ageYears + "y" + real.ageDays + "d stage=" + stage
                    + " milestones=" + m + " alive=" + real.alive + " PASS=" + ok);
        }
        System.out.println("TODDLER-AUDIT born=" + born + "/20 toddler8=" + toddler8
                + " pass=" + pass + "/20 rate=" + (pass / 20.0));
        System.out.println("AUDIT DONE");
    }
}

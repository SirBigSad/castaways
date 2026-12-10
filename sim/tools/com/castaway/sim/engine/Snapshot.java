package com.castaway.sim.engine;
import java.util.*;
/** One day of the island as JSON, for the UI prototype. args: seed day */
public final class Snapshot {
    static String q(String s) { return s == null ? "null" : "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""; }
    static String clock(Sim sim, long minute) {
        int h = sim.hourOfMinute(minute), m = sim.minuteOfMinute(minute); int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
    }
    public static void main(String[] a) throws Exception {
        Sim sim = Sim.create(Long.parseLong(a[0]), 1795737600000L);
        int day = Integer.parseInt(a[1]);
        // scan mode: print death and birth days
        if (a.length > 2) {
            Set<Integer> seen = new HashSet<>(); int n = 0;
            for (int d = 0; d < day; d++) { sim.advance(Sim.DAY_MINUTES);
                for (Person p : sim.people) { if (!p.alive && p.deathCause != null && seen.add(p.id)) System.out.println("death day " + d + " " + p.fullName() + " " + p.ageYears + " " + p.deathNote);
                    if (p.motherId >= 0 && seen.add(1000 + p.id)) System.out.println("birth day " + d + " " + p.fullName()); }
                if (sim.people.size() != n) { n = sim.people.size(); } }
            return;
        }
        sim.advance(day * Sim.DAY_MINUTES + 11 * 60 + 40); // stop at 7:40 PM island time
        long now = sim.elapsedMinutes;
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"day\":").append(sim.dayNumber() + 1).append(",\"date\":").append(q(Calendar.formatDate(sim))).append(",\"clock\":").append(q(clock(sim, now)));
        sb.append(",\"fire\":").append(sim.island.fireLit).append(",\"fireFuel\":").append((int) sim.island.fireFuel)
          .append(",\"meals\":").append((int) sim.island.totalMeals(now)).append(",\"waterGal\":").append(q(Units.gallonsWhole(sim.island.storedWaterLitres(now))))
          .append(",\"storm\":").append(sim.island.storm).append(",\"rain\":").append(sim.island.rainMmPerHour).append(",\"tempC\":").append(sim.island.tempC)
          .append(",\"shelter\":").append(sim.island.hasShelter());
        sb.append(",\"people\":[");
        boolean first = true;
        for (Person p : sim.people) {
            if (!first) sb.append(','); first = false;
            sb.append("{\"id\":").append(p.id).append(",\"first\":").append(q(p.firstName)).append(",\"last\":").append(q(p.lastName))
              .append(",\"age\":").append(p.ageYears).append(",\"female\":").append(p.female).append(",\"bg\":").append(q(p.background))
              .append(",\"alive\":").append(p.alive).append(",\"departed\":").append(p.departed).append(",\"born\":").append(p.motherId >= 0)
              .append(",\"mother\":").append(p.motherId).append(",\"father\":").append(p.fatherId).append(",\"partner\":").append(p.partnerId)
              .append(",\"pregnant\":").append(p.pregnant);
            if (!p.alive) { sb.append(",\"deathDay\":").append(p.deathCause == null ? -1 : p.deathMinute / 1440 + 1).append(",\"deathNote\":").append(q(p.deathNote)).append('}'); continue; }
            Body b = p.body; Mind m = p.mind;
            sb.append(",\"doing\":").append(q(p.ageYears == 0 ? "" : Aliveness.activitySentence(sim, p)))
              .append(",\"health\":").append((int) b.overallHealth()).append(",\"hunger\":").append((int) b.hunger).append(",\"thirst\":").append((int) b.thirst)
              .append(",\"energy\":").append((int) b.energy).append(",\"sleep\":").append((int) b.sleep)
              .append(",\"hope\":").append((int) m.hope).append(",\"morale\":").append((int) m.morale).append(",\"stress\":").append((int) m.stress).append(",\"will\":").append((int) m.willToLive)
              .append(",\"voice\":").append(Voice.styleOf(p));
            sb.append(",\"conditions\":[");
            boolean f2 = true;
            for (BodyCondition c : b.conditions) { if (WoundCare.isInsectBite(c) && c.severity < 20) continue; if (!f2) sb.append(','); f2 = false;
                sb.append("{\"type\":").append(q(c.type.name())).append(",\"part\":").append(q(c.part == null ? "" : c.part.displayName)).append(",\"sev\":").append((int) c.severity)
                  .append(",\"note\":").append(q(c.note)).append(",\"days\":").append((now - c.onsetMinute) / 1440).append('}'); }
            sb.append("]");
            Person mourn = Realism.mourned(sim, p);
            sb.append(",\"mourning\":").append(q(mourn == null ? null : mourn.firstName));
            sb.append(",\"promise\":").append(q(p.promiseActivity == null ? null : Realism.promiseDetail(p.promiseActivity)));
            sb.append(",\"ties\":[");
            List<Person> others = new ArrayList<>();
            for (Person o : sim.people) if (o.alive && o.id != p.id && !o.departed && o.ageYears > 0) others.add(o);
            others.sort((x, y) -> Double.compare(Math.abs(p.affinityTo(y.id)), Math.abs(p.affinityTo(x.id))));
            for (int i = 0; i < Math.min(5, others.size()); i++) { Person o = others.get(i); if (i > 0) sb.append(',');
                sb.append("{\"id\":").append(o.id).append(",\"aff\":").append((int) p.affinityTo(o.id)).append(",\"grat\":").append((int) m.gratitudeTo(o.id)).append(",\"resent\":").append((int) m.resentmentTo(o.id)).append('}'); }
            sb.append("],\"memories\":[");
            List<Memory> mem = new ArrayList<>(m.episodic); mem.sort((x, y) -> Double.compare(y.weight, x.weight));
            int k = 0; for (Memory me : mem) { if (me.text == null || me.text.contains(" vs. ")) continue; if (k > 0) sb.append(','); sb.append("{\"t\":").append(q(me.text)).append(",\"k\":").append(q(me.kind)).append('}'); if (++k >= 5) break; }
            sb.append("],\"thought\":");
            Thought th = Aliveness.latestThought(p); sb.append(q(th == null ? null : th.text));
            sb.append('}');
        }
        sb.append("],\"log\":[");
        first = true;
        for (EventLog.Entry e : sim.log.since(now - 3L * 1440)) {
            if (!first) sb.append(','); first = false;
            sb.append("{\"d\":").append(e.minute / 1440 + 1).append(",\"t\":").append(q(clock(sim, e.minute))).append(",\"c\":").append(q(e.category)).append(",\"p\":").append(e.personId).append(",\"x\":").append(q(e.text)).append('}');
        }
        sb.append("],\"contrib\":{");
        first = true; for (var en : Realism.contributions(sim).entrySet()) { if (!first) sb.append(','); first = false; sb.append('"').append(en.getKey()).append("\":").append(en.getValue()); }
        sb.append("}}");
        System.out.println(sb);
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.7 group 6 probe: love / grief / power deeper — courtship,
 * unrequited love, cross-faction love, remarriage, demagogues /
 * scapegoating / cults, justice vs revenge, exile and return.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v17g6
 * $(find src test -name '*.java') && java -cp /tmp/v17g6
 * com.castaway.sim.engine.ProbeV17LoveGriefPower}
 *
 * <p>Staged sections mirror the baseline ProbeV17 staging (same seeds,
 * same setups) so the three baseline failures can be checked directly
 * against their root causes; the live section is 3 seeds x 365 days.
 */
public final class ProbeV17LoveGriefPower {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    private static int countLog(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && (sub == null || e.text.contains(sub))) n++;
        }
        return n;
    }

    private static int countLogAny(Sim sim, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (sub == null || e.text.contains(sub)) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        stagedCourtship();
        stagedUnrequited();
        stagedScapegoat();
        stagedDemagogueAndCult();
        stagedRemarriage();
        stagedCrossFactionLove();
        stagedJusticeAndRevenge();
        stagedExileReturns();
        migrationAndDeterminism();
        liveCountsAndBalance();
        uniquenessLive();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged: courtship

    private static void stagedCourtship() {
        System.out.println("=== Courtship — staged (baseline mirror) ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person rosa = sim.getPerson(4);
        frank.changeAffinity(4, 60);
        rosa.changeAffinity(0, 60);
        for (int i = 0; i < 300; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  courtshipsStarted=" + sim.loveGriefPower.courtshipsStarted
                + " completed=" + sim.loveGriefPower.courtshipsCompleted);
        check(sim.loveGriefPower.courtshipsStarted > 0, "courtship starts (0 in 300 days)");
        LoveGriefPower.Courtship c = null;
        for (LoveGriefPower.Courtship cc : sim.loveGriefPower.courtships) { c = cc; break; }
        if (c != null) {
            Person a = sim.getPerson(c.aId);
            Person b = sim.getPerson(c.bId);
            a.changeAffinity(b.id, 80);
            b.changeAffinity(a.id, 80);
            c.stage = 3;
            for (int i = 0; i < 100 && sim.loveGriefPower.courtships.contains(c); i++) {
                sim.loveGriefPower.tickDaily(sim);
            }
            check(!sim.loveGriefPower.courtships.contains(c), "a courtship completes");
            check(a.partnerId == b.id && b.partnerId == a.id, "completion sets the partnership both ways");
            check(sim.loveGriefPower.courtshipsCompleted >= 1, "completion is counted");
            check(countLogAny(sim, "are together now") + countLogAny(sim, "said yes") >= 1,
                    "completion is logged");
        }
        // The gift and the asking deepen the bond, so a courtship that
        // started at the 40 minimum normally ends in yes, not "not yet".
        Sim sim2 = fresh(11L);
        Person maya = sim2.getPerson(1);
        Person tyler = sim2.getPerson(7);
        maya.changeAffinity(7, 40);
        tyler.changeAffinity(1, 40);
        int completedBefore = sim2.loveGriefPower.courtshipsCompleted;
        for (int i = 0; i < 300; i++) sim2.loveGriefPower.tickDaily(sim2);
        System.out.println("  minimum-start courtships completed="
                + (sim2.loveGriefPower.courtshipsCompleted - completedBefore)
                + " started=" + sim2.loveGriefPower.courtshipsStarted);
        check(sim2.loveGriefPower.courtshipsCompleted > completedBefore,
                "a minimum-affinity courtship completes instead of always ending 'not yet'");
    }

    // ------------------------------------------------------------ staged: unrequited

    private static void stagedUnrequited() {
        System.out.println("=== Unrequited love — staged (baseline failure 1) ===");
        // Baseline root cause: the old beloved bar (< 10) never opened —
        // Daniel's seeded affinity to Maya is +7, so changeAffinity(1, 5)
        // lands at 12, above the bar. The bars are now lover 30+,
        // beloved < 35 when taken, < 15 when free.
        Sim sim2 = fresh(7L);
        Person maya2 = sim2.getPerson(1);
        Person daniel2 = sim2.getPerson(5);
        daniel2.partnerId = 0; // Daniel is taken, by someone else
        maya2.changeAffinity(5, 70);
        daniel2.changeAffinity(1, 5);
        System.out.println("  maya aff->daniel=" + maya2.affinityTo(5)
                + " daniel aff->maya=" + daniel2.affinityTo(1));
        double moodBefore = maya2.mind.mood;
        double hopeBefore = maya2.mind.hope;
        double willBefore = maya2.mind.willToLive;
        for (int i = 0; i < 200; i++) sim2.loveGriefPower.tickDaily(sim2);
        System.out.println("  unrequited=" + sim2.loveGriefPower.unrequitedLoves
                + " maya mood " + (int) moodBefore + " -> " + (int) maya2.mind.mood
                + " hope " + (int) hopeBefore + " -> " + (int) maya2.mind.hope
                + " will " + (int) willBefore + " -> " + (int) maya2.mind.willToLive);
        check(sim2.loveGriefPower.unrequitedLoves >= 1, "unrequited love pines (0 in 200 days)");
        check(maya2.mind.mood < moodBefore, "unrequited love hurts the lover's mood (measurable)");
        check(maya2.mind.hope < hopeBefore || maya2.mind.willToLive < willBefore,
                "unrequited love hurts the lover's hope / will to live (measurable)");
        boolean pineThought = false;
        for (Thought t : maya2.mind.thoughts) {
            if ("attraction".equals(t.trigger) && t.text.contains("Daniel")) pineThought = true;
        }
        check(pineThought, "the pining is a thought the person page can show");
        double attraction = sim2.relationships.relationship(sim2, maya2, daniel2).attraction;
        check(attraction > 0, "the pining is recorded as attraction in the pair texture");
        check(countLog(sim2, EventLog.MIND, "loves Daniel") >= 1
                || countLogAny(sim2, "keeps glancing at Daniel") >= 1
                || countLogAny(sim2, "in love with someone who will never love") >= 1,
                "unrequited love is logged");
        // And it ends: the lover gets over it when the feeling fades.
        maya2.changeAffinity(5, -100);
        sim2.loveGriefPower.tickDaily(sim2);
        check(!sim2.loveGriefPower.unrequited.containsKey(maya2.id),
                "unrequited love ends when the lover gets over it");
    }

    // ------------------------------------------------------------ staged: scapegoat

    private static void stagedScapegoat() {
        System.out.println("=== Scapegoating — staged (baseline failure 2) ===");
        // Baseline root cause: the death was consumed (lastBlamed set)
        // BEFORE the single 20% roll, so one failed roll buried the
        // event forever. The death now stays blameable for 30 days.
        Sim sim = fresh(20261127L);
        Person marcus = sim.getPerson(8);
        marcus.skills[Types.Skill.LEADERSHIP.ordinal()] = 70;
        marcus.mind.extraversion = 90;
        for (int i = 0; i < 200; i++) sim.loveGriefPower.tickDaily(sim);
        Person kevin = sim.getPerson(3);
        sim.die(kevin, Types.DeathCause.ASTHMA, "died of an asthma attack");
        long deathMinute = kevin.deathMinute;
        // The blame window is 30 days; run past it to prove the window
        // (and the one-a-month cooldown) rather than a lucky first roll.
        for (int i = 0; i < 200; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  scapegoatings=" + sim.loveGriefPower.scapegoatings
                + " lastBlamed=" + sim.loveGriefPower.lastBlamedDeathMinute);
        check(sim.loveGriefPower.scapegoatings > 0, "a bad death finds a scapegoat (0 in 200 days)");
        check(sim.loveGriefPower.lastBlamedDeathMinute == deathMinute,
                "the blamed death is the one that happened");
        check(countLogAny(sim, "blamed") + countLogAny(sim, "fault")
                + countLogAny(sim, "to blame") >= 1,
                "scapegoating is logged");
        // A second death soon after does not produce a second
        // scapegoating inside the one-a-month cooldown.
        Sim sim2 = fresh(20261127L);
        sim2.die(sim2.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
        for (int i = 0; i < 200 && sim2.loveGriefPower.scapegoatings == 0; i++) {
            sim2.loveGriefPower.tickDaily(sim2);
        }
        int first = sim2.loveGriefPower.scapegoatings;
        sim2.die(sim2.getPerson(2), Types.DeathCause.INFECTION, "died of an infection");
        for (int i = 0; i < 10; i++) sim2.loveGriefPower.tickDaily(sim2);
        check(sim2.loveGriefPower.scapegoatings == first,
                "at most one scapegoating a month (cooldown), got " + sim2.loveGriefPower.scapegoatings);
        // An unsolved murder draws suspicion onto the suspect.
        Sim sim3 = fresh(20261127L);
        sim3.darkDeeds.unsolvedVictimId = 3;
        sim3.darkDeeds.unsolvedSuspectId = 8;
        sim3.die(sim3.getPerson(3), Types.DeathCause.INJURY, "was killed");
        for (int i = 0; i < 200 && sim3.loveGriefPower.scapegoatings == 0; i++) {
            sim3.loveGriefPower.tickDaily(sim3);
        }
        check(sim3.loveGriefPower.scapegoatings >= 1, "a killing finds a scapegoat");
        boolean blamedSuspect = countLogAny(sim3, "would not meet anyone's eye") >= 1
                || countLogAny(sim3, "was no accident") >= 1;
        check(blamedSuspect, "with an unsolved killing, suspicion falls on the suspect");
    }

    // ------------------------------------------------------------ staged: demagogue + cult

    private static void stagedDemagogueAndCult() {
        System.out.println("=== Demagogue + cult — staged (baseline failure 3, staged half) ===");
        Sim sim = fresh(20261127L);
        Person marcus = sim.getPerson(8);
        marcus.skills[Types.Skill.LEADERSHIP.ordinal()] = 70;
        marcus.mind.extraversion = 90;
        // Four followers: affinity >= 50 to Marcus.
        for (int id : new int[]{0, 1, 2, 4}) {
            sim.getPerson(id).changeAffinity(8, 60);
        }
        for (int i = 0; i < 200; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  demagogue=" + sim.loveGriefPower.demagogueId
                + " speeches=" + sim.loveGriefPower.speeches
                + " cults=" + sim.loveGriefPower.cults
                + " cultSpeeches=" + sim.loveGriefPower.cultSpeeches
                + " maxFollowers=" + sim.loveGriefPower.maxFollowers);
        check(sim.loveGriefPower.demagogueId == 8, "a loud leader becomes the camp's voice");
        check(sim.loveGriefPower.speeches > 0, "the demagogue speaks");
        check(sim.loveGriefPower.cults >= 1, "four followers make a cult of personality");
        check(sim.loveGriefPower.cultSpeeches > 0, "cult speeches happen");
        check(countLogAny(sim, "cult of personality") + countLogAny(sim, "hang on everything") >= 1,
                "the cult is logged (either variant)");
        check(!sim.loveGriefPower.frontLine(sim).isEmpty(), "front line says something once there is power");
        check(sim.loveGriefPower.factionPowerLine(sim, new Faction(99, "No Such Faction", 0)) != null,
                "faction power line never throws");
    }

    // ------------------------------------------------------------ staged: remarriage

    private static void stagedRemarriage() {
        System.out.println("=== Remarriage after death — staged ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person grace = sim.getPerson(6);
        Person daniel = sim.getPerson(5);
        // Frank and Grace are married; Frank dies; Grace is widowed.
        frank.partnerId = 6;
        grace.partnerId = 0;
        frank.married = true;
        grace.married = true;
        frank.weddingMinute = 0;
        grace.weddingMinute = 0;
        sim.die(frank, Types.DeathCause.INFECTION, "died of an infection");
        // A widow still shows as widowed, not as married to the dead.
        String widowedSummary = sim.loveGriefPower.summary(sim, grace);
        System.out.println("  widowed summary: " + widowedSummary);
        check(widowedSummary.contains("Widowed"), "a widow's page says widowed");
        // The mourning month must pass before she courts again.
        sim.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        grace.changeAffinity(5, 70);
        daniel.changeAffinity(6, 70);
        for (int i = 0; i < 300 && sim.loveGriefPower.remarriages == 0; i++) {
            sim.loveGriefPower.tickDaily(sim);
        }
        System.out.println("  remarriages=" + sim.loveGriefPower.remarriages
                + " grace partner=" + grace.partnerId + " married=" + grace.married);
        check(sim.loveGriefPower.remarriages >= 1, "a widow remarries after the mourning month");
        check(grace.partnerId == daniel.id && daniel.partnerId == grace.id,
                "remarriage sets the partnership both ways");
        check(countLogAny(sim, "married again") >= 1, "the remarriage is logged as 'again'");
        String remarriedSummary = sim.loveGriefPower.summary(sim, grace);
        check(remarriedSummary.contains("Married again"), "a remarried person's page says so");
        // A partner who sailed away frees the one left behind, too.
        Sim sim2 = fresh(20261127L);
        Person frank2 = sim2.getPerson(0);
        Person grace2 = sim2.getPerson(6);
        Person daniel2 = sim2.getPerson(5);
        frank2.partnerId = 6;
        grace2.partnerId = 0;
        frank2.married = true;
        grace2.married = true;
        sim2.depart(frank2, "sailed away on the raft, and did not come back");
        sim2.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        grace2.changeAffinity(5, 70);
        daniel2.changeAffinity(6, 70);
        for (int i = 0; i < 300 && sim2.loveGriefPower.remarriages == 0; i++) {
            sim2.loveGriefPower.tickDaily(sim2);
        }
        check(sim2.loveGriefPower.remarriages >= 1, "a partner left behind by a departure remarries");
    }

    // ------------------------------------------------------------ staged: cross-faction love

    private static void stagedCrossFactionLove() {
        System.out.println("=== Cross-faction love — staged ===");
        Sim sim = fresh(20261127L);
        Faction fa = new Faction(1, "The Beach Crew", 0);
        fa.memberIds.add(5); // Daniel
        fa.memberIds.add(1); // Maya
        fa.memberIds.add(7); // Tyler
        Faction fb = new Faction(2, "The Fire Keepers", 0);
        fb.memberIds.add(4); // Rosa
        fb.memberIds.add(8); // Marcus
        fb.memberIds.add(6); // Grace
        sim.factions.add(fa);
        sim.factions.add(fb);
        sim.nextFactionId = 3;
        Person daniel = sim.getPerson(5);
        Person rosa = sim.getPerson(4);
        daniel.partnerId = 4;
        rosa.partnerId = 5;
        Person maya = sim.getPerson(1);
        double mayaToDanielBefore = maya.affinityTo(5);
        for (int i = 0; i < 200; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  crossFactionLoves=" + sim.loveGriefPower.crossFactionLoves
                + " tensions=" + sim.loveGriefPower.crossFactionTensions
                + " maya->daniel " + (int) mayaToDanielBefore + " -> " + (int) maya.affinityTo(5));
        check(sim.loveGriefPower.crossFactionLoves >= 1, "cross-faction love is noticed");
        check(maya.affinityTo(5) < mayaToDanielBefore,
                "cross-faction love costs the lover standing with their own faction");
        check(fa.tensions.containsKey(fb.id) || sim.loveGriefPower.crossFactionTensions > 0,
                "cross-faction love creates a named tension between the factions");
        check(countLogAny(sim, "different factions") >= 1, "cross-faction love is logged");
        String powerLine = sim.loveGriefPower.factionPowerLine(sim, fa);
        check(powerLine != null, "faction power line never throws");
    }

    // ------------------------------------------------------------ staged: justice + exile

    private static void stagedJusticeAndRevenge() {
        System.out.println("=== Justice vs revenge — staged ===");
        Sim sim = fresh(20261127L);
        Customs.Trial trial = new Customs.Trial(0, 8, "theft", "strong", sim.elapsedMinutes);
        trial.resolvedMinute = sim.elapsedMinutes;
        trial.verdict = "guilty";
        sim.customs.trialRecord().add(trial);
        // Marcus owns a tool: revenge must really break it, not just say so.
        Tool club = new Tool(Types.ToolType.CLUB, 8, "a stout club");
        sim.island.tools.add(club);
        int before = sim.loveGriefPower.forgiven + sim.loveGriefPower.revenges;
        sim.loveGriefPower.tickDaily(sim);
        sim.loveGriefPower.tickDaily(sim);
        int after = sim.loveGriefPower.forgiven + sim.loveGriefPower.revenges;
        System.out.println("  forgiven=" + sim.loveGriefPower.forgiven
                + " revenges=" + sim.loveGriefPower.revenges + " club condition=" + club.condition);
        check(after == before + 1, "one justice choice per trial, got " + (after - before));
        if (sim.loveGriefPower.revenges > 0) {
            check(club.condition == 5, "revenge really breaks the offender's best tool (condition " + club.condition + ")");
            check(countLogAny(sim, "threw it in the sea") >= 1, "the tool revenge is logged");
        } else {
            check(sim.loveGriefPower.forgiven == 1, "forgiveness is counted when it is chosen");
            check(countLogAny(sim, "forgave") >= 1, "forgiveness is logged");
        }
        // Exactly once: a third tick decides nothing new.
        sim.loveGriefPower.tickDaily(sim);
        check(sim.loveGriefPower.forgiven + sim.loveGriefPower.revenges == after,
                "no second justice choice for the same trial");
        // Revenge must be exercised too, not just forgiveness: fresh
        // sims until the 50/50 roll lands on revenge, with and without
        // an owned tool to break.
        boolean revengeSeen = false;
        for (long seed = 1000L; seed < 1010L && !revengeSeen; seed++) {
            Sim s = fresh(seed);
            Customs.Trial tr = new Customs.Trial(0, 8, "theft", "strong", s.elapsedMinutes);
            tr.resolvedMinute = s.elapsedMinutes;
            tr.verdict = "guilty";
            s.customs.trialRecord().add(tr);
            Tool club2 = new Tool(Types.ToolType.CLUB, 8, "a stout club");
            s.island.tools.add(club2);
            s.loveGriefPower.tickDaily(s);
            if (s.loveGriefPower.revenges > 0) {
                revengeSeen = true;
                check(club2.condition == 5,
                        "revenge really breaks the offender's best tool (condition " + club2.condition + ")");
                check(countLogAny(s, "threw it in the sea") >= 1, "the tool revenge is logged");
            }
        }
        check(revengeSeen, "revenge fires on some seed (10 tries)");
        boolean shunningSeen = false;
        for (long seed = 2000L; seed < 2010L && !shunningSeen; seed++) {
            Sim s = fresh(seed);
            Customs.Trial tr = new Customs.Trial(0, 8, "theft", "strong", s.elapsedMinutes);
            tr.resolvedMinute = s.elapsedMinutes;
            tr.verdict = "guilty";
            s.customs.trialRecord().add(tr);
            s.loveGriefPower.tickDaily(s);
            if (s.loveGriefPower.revenges > 0) {
                shunningSeen = true;
                check(countLogAny(s, "would not speak to") + countLogAny(s, "chose revenge over justice") >= 1,
                        "revenge without a tool to break is logged (either variant)");
            }
        }
        check(shunningSeen, "tool-less revenge fires on some seed (10 tries)");
    }

    private static void stagedExileReturns() {
        System.out.println("=== Exile and return — staged ===");
        Sim sim = fresh(20261127L);
        // Two people came back the same day: both must be marked, once each.
        Person tyler = sim.getPerson(7);
        Person marcus = sim.getPerson(8);
        tyler.exileMinute = 1000;
        tyler.exiled = false;
        marcus.exileMinute = 2000;
        marcus.exiled = false;
        sim.loveGriefPower.tickDaily(sim);
        System.out.println("  exileReturnsMarked=" + sim.loveGriefPower.exileReturnsMarked);
        check(sim.loveGriefPower.exileReturnsMarked == 2, "two returns the same day are both marked");
        sim.loveGriefPower.tickDaily(sim);
        check(sim.loveGriefPower.exileReturnsMarked == 2, "a return is never marked twice");
        check(countLogAny(sim, "is back in the camp for good") >= 1, "the return is logged");
        // Old-save seeding: a save without the returnsMarked key must not
        // log belated homecomings for returns that happened long ago.
        Sim sim2 = fresh(20261127L);
        Person tyler2 = sim2.getPerson(7);
        tyler2.exileMinute = 1000;
        tyler2.exiled = false;
        Map<String, Object> m = sim2.toJsonMap();
        @SuppressWarnings("unchecked")
        Map<String, Object> lg = (Map<String, Object>) m.get("loveGriefPower");
        lg.remove("returnsMarked");
        lg.remove("returnsSeeded");
        Sim loaded = Sim.fromJsonMap(m);
        check(!loaded.loveGriefPower.returnsSeeded, "an old save loads with returns unseeded");
        int logBefore = countLogAny(loaded, "is back in the camp for good");
        loaded.loveGriefPower.tickDaily(loaded);
        check(loaded.loveGriefPower.returnsSeeded, "the first tick seeds silently");
        check(countLogAny(loaded, "is back in the camp for good") == logBefore,
                "no belated return line for a homecoming from before the upgrade");
        check(loaded.loveGriefPower.exileReturnsMarked == 1, "the seeded return is counted, not logged");
    }

    // ------------------------------------------------------------ migration + determinism

    private static void migrationAndDeterminism() {
        System.out.println("=== Migration + determinism ===");
        // A v1.6.2-shaped save (no loveGriefPower key, no loveRngState)
        // loads, keeps its RNG streams, and advances a day.
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        Map<String, Object> m = sim.toJsonMap();
        m.remove("loveGriefPower");
        m.remove("loveRngState");
        Sim loaded = Sim.fromJsonMap(m);
        check(loaded.loveGriefPower.courtshipsStarted == 0, "an old save loads with no courtships");
        check(loaded.loveGriefPower.demagogueId == -1, "an old save loads with no demagogue");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() == sim.aliveCount(), "an old save advances a day");
        // Round trip: save -> load -> one day == same world advanced one day.
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        String json = a.toJson();
        Sim b = Sim.fromJson(json);
        a.advance(Sim.DAY_MINUTES);
        b.advance(Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "save/load round trip is byte-identical after a day");
        // Two fresh runs on one seed are identical.
        Sim c = fresh(99L);
        Sim d = fresh(99L);
        c.advance(30 * Sim.DAY_MINUTES);
        d.advance(30 * Sim.DAY_MINUTES);
        check(c.toJson().equals(d.toJson()), "same seed, same 30 days, byte-identical");
        System.out.println("  migration + determinism OK");
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts + balance (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 42L, 99L};
        int aliveTotal = 0;
        int wipes = 0;
        int courtships = 0, completed = 0, remarriages = 0, unrequited = 0;
        int crossFaction = 0, speeches = 0, demagogues = 0, cults = 0;
        int scapegoats = 0, forgiven = 0, revenges = 0, returns = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            LoveGriefPower lg = sim.loveGriefPower;
            courtships += lg.courtshipsStarted;
            completed += lg.courtshipsCompleted;
            remarriages += lg.remarriages;
            unrequited += lg.unrequitedLoves;
            crossFaction += lg.crossFactionLoves;
            speeches += lg.speeches;
            cults += lg.cults;
            scapegoats += lg.scapegoatings;
            forgiven += lg.forgiven;
            revenges += lg.revenges;
            returns += lg.exileReturnsMarked;
            if (lg.demagogueId >= 0) demagogues++;
            System.out.println("  seed " + seed + " alive=" + alive
                    + " courtships=" + lg.courtshipsStarted + "/" + lg.courtshipsCompleted
                    + " remarriages=" + lg.remarriages
                    + " unrequited=" + lg.unrequitedLoves
                    + " crossFaction=" + lg.crossFactionLoves
                    + " demagogue=" + lg.demagogueId + " speeches=" + lg.speeches
                    + " cults=" + lg.cults + " scapegoats=" + lg.scapegoatings
                    + " forgiven=" + lg.forgiven + " revenges=" + lg.revenges
                    + " returns=" + lg.exileReturnsMarked);
        }
        double mean = aliveTotal / (double) seeds.length;
        System.out.println("  totals: courtships=" + courtships + "/" + completed
                + " remarriages=" + remarriages + " unrequited=" + unrequited
                + " crossFaction=" + crossFaction + " speeches=" + speeches
                + " demagogues=" + demagogues + " cults=" + cults
                + " scapegoats=" + scapegoats + " forgiven=" + forgiven
                + " revenges=" + revenges + " returns=" + returns
                + " alive mean=" + mean + " wipes=" + wipes);
        check(speeches > 0, "demagogue speeches happen in live play (baseline failure 3)");
        check(demagogues >= 2, "a demagogue forms in most year-long runs (got " + demagogues + "/3)");
        check(unrequited > 0, "unrequited love happens in live play");
        check(scapegoats > 0, "scapegoating happens in live play");
        check(courtships > 0, "courtships happen in live play");
        check(mean >= 5.0 && mean <= 8.0, "365d alive mean stays in the v1.6.2 band 5-8 (got " + mean + ")");
        // The baseline wipe rate is 1 in 6, so 0 wipes in 3 seeds would
        // fail ~42% of runs by chance alone; at most 1 is the honest
        // bound for a 3-seed sample (the 6-seed Bal6 run is the real
        // balance check). A wipe also moves seeds between runs — run 1
        // wiped seed 42, run 2 wiped seed 99 — which is path variance,
        // not a systematic break.
        check(wipes <= 1, "at most 1 wipe in 3 seeds (baseline: 1 wipe in 6)");
    }

    // ------------------------------------------------------------ uniqueness (live)

    private static void uniquenessLive() {
        System.out.println("=== Uniqueness (live, exact duplicates) ===");
        for (long seed : new long[]{20261127L, 42L}) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            Set<String> seen = new HashSet<>();
            int dupes = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text == null) continue;
                if (!seen.add(e.text)) dupes++;
            }
            System.out.println("  seed " + seed + " log entries=" + sim.log.entries().size()
                    + " exact duplicates=" + dupes);
            check(dupes == 0, "no exact-duplicate log sentence in a year (seed " + seed + ")");
        }
    }
}

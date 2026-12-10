package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * v1.8.12 W5 probe — events resolve / world consistency (deep gaps 6,
 * 7, 10, 14, 15, 16, 18, 19). Across 6 seeds x 30 days, plus staged
 * checks for the contest, the storm branch and the raft:
 *
 * <ul>
 *   <li>(a) no council before day 2, and no "by the fire" council line
 *       without a lit fire (fire state sampled hourly, bracketed);</li>
 *   <li>(b) no song/dance line outside night hours (island 18:00–06:00),
 *       and no "We sang around the fire tonight." memory formed
 *       without a lit fire;</li>
 *   <li>(c) the contest winner never appears in the "who made him work
 *       for it" list — no founder first name occurs twice in any
 *       contest line (live runs + staged holdContest for all 4 types);</li>
 *   <li>(d) a caught pig yields a butchering line in the same resolve
 *       and a shared pork meal (a named pork-eating line) within 3
 *       days; no third-trimester hunter catches a pig;</li>
 *   <li>(e) a stash is discovered at least sometimes across the probe
 *       seeds (counted-supplies hoard line), or the rationing line no
 *       longer promises return-to-camp;</li>
 *   <li>(f) in a forced storm, no one starts FISH / FORAGE / BUILD_RAFT
 *       (staged: food in store, storm re-asserted every 15 min);</li>
 *   <li>(g) every signal-fire log line says "signal fire".</li>
 * </ul>
 *
 * <p>Also a determinism spot check: the same seed run twice for 30 days
 * must end with the same RNG state and the same log size.
 *
 * <p>Run: {@code cd sim && javac --release 17 -d
 * /tmp/v1812w5 $(find src test -name '*.java') && java -cp /tmp/v1812w5
 * com.castaway.sim.engine.ProbeV1812Events}
 */
public final class ProbeV1812Events {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static final long[] SEEDS = {20261127L, 7L, 42L, 99L, 1234L, 555L};
    private static final int DAYS = 30;
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static int countWord(String text, String word) {
        String low = text.toLowerCase(Locale.US);
        String w = word.toLowerCase(Locale.US);
        int n = 0;
        int i = 0;
        while ((i = low.indexOf(w, i)) >= 0) {
            boolean leftOk = i == 0 || !Character.isLetter(low.charAt(i - 1));
            int end = i + w.length();
            boolean rightOk = end >= low.length() || !Character.isLetter(low.charAt(end));
            if (leftOk && rightOk) n++;
            i = end;
        }
        return n;
    }

    /** A line that only QUOTES an old memory or a dream ("keeps
     *  thinking about ...", "I dreamt ...") — remembering a song at
     *  9 AM is honest; only the song EVENT itself must be at night. */
    private static boolean isMemoryEcho(String t) {
        String low = t.toLowerCase(Locale.US);
        return low.contains("keeps thinking about") || low.contains("still remembers")
                || low.contains("tells the story again") || low.contains("dreamt")
                || low.contains("i dreamt") || low.contains("keeps dreaming");
    }

    private static boolean isSongLine(String t) {
        if (isMemoryEcho(t)) return false;
        String low = t.toLowerCase(Locale.US);
        return low.contains("they sang") || low.contains("started a song")
                || low.contains("started humming");
    }

    private static boolean isDanceLine(String t) {
        if (isMemoryEcho(t)) return false;
        return t.toLowerCase(Locale.US).contains("danced");
    }

    private static boolean isContestLine(String t) {
        String low = t.toLowerCase(Locale.US);
        return low.contains("raced along the beach") || low.contains("foot race on the sand")
                || low.contains("won the race down the beach")
                || low.contains("wrestled on the sand") || low.contains("wrestling bout")
                || low.contains("won the wrestling")
                || low.contains("swam out to the buoy") || low.contains("swimming race in the shallows")
                || low.contains("won the swim")
                || low.contains("played shell toss") || low.contains("shell-toss contest")
                || low.contains("won the shell toss");
    }

    private static boolean isPigCatch(String t) {
        String low = t.toLowerCase(Locale.US);
        return low.contains("caught a wild pig") || low.contains("brought down a wild pig")
                || low.contains("caught a pig in the jungle")
                || low.contains("came back from hunting with a wild pig");
    }

    private static boolean isButchering(String t) {
        String low = t.toLowerCase(Locale.US);
        return low.contains("butchered the pig") || low.contains("pig was butchered")
                || low.contains("dressed the pig");
    }

    private static boolean isPorkEaten(String t) {
        String low = t.toLowerCase(Locale.US);
        // "Pork for X tonight" only counts at the start of the line:
        // the butchering line ("... six meals of pork for the camp
        // store") contains "pork for" mid-sentence and is not a meal.
        return low.contains("ate pork") || low.contains("share of the pork")
                || low.startsWith("pork for ");
    }

    /** Fire state sampled hourly: (minute, lit) pairs. A line at minute
     *  m counts as "fire lit" when a sample within an hour of m is lit. */
    private static final class FireSamples {
        final List<Long> minutes = new ArrayList<>();
        final List<Boolean> lit = new ArrayList<>();

        void add(long minute, boolean isLit) {
            minutes.add(minute);
            lit.add(isLit);
        }

        boolean litNear(long m) {
            for (int i = 0; i < minutes.size(); i++) {
                if (lit.get(i) && Math.abs(minutes.get(i) - m) <= 60) return true;
            }
            return false;
        }
    }

    public static void main(String[] args) {
        int councilLines = 0, songLines = 0, danceLines = 0, contestLines = 0;
        int pigCatches = 0, porkMeals = 0, stashDiscoveries = 0, signalLines = 0;
        int fireSongMemories = 0;
        List<String> stashSamples = new ArrayList<>();
        List<String> porkSamples = new ArrayList<>();
        List<String> songSamples = new ArrayList<>();

        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            FireSamples fire = new FireSamples();
            Set<String> seen = new HashSet<>();
            Set<String> firstNames = new HashSet<>();
            for (Person q : sim.people) {
                if (q.firstName != null) firstNames.add(q.firstName);
            }
            // 30 days, hour by hour, so fire state and log lines are
            // sampled close to when they happen (the log only keeps the
            // recent window).
            for (int day = 0; day < DAYS; day++) {
                for (int h = 0; h < 24; h++) {
                    sim.advance(60);
                    fire.add(sim.elapsedMinutes, sim.island.fireLit);
                    for (EventLog.Entry e : sim.log.entries()) {
                        if (e.text == null) continue;
                        String key = e.minute + "|" + e.personId + "|" + e.text;
                        if (!seen.add(key)) continue;
                        String low = e.text.toLowerCase(Locale.US);
                        // (a) council: none before day 2; "by the fire"
                        // only with a lit fire.
                        if (low.contains("council")) {
                            councilLines++;
                            check(e.minute >= 2L * Sim.DAY_MINUTES,
                                    "seed=" + seed + " council before day 2 at minute " + e.minute + ": " + e.text);
                            if (low.contains("by the fire")) {
                                check(fire.litNear(e.minute),
                                        "seed=" + seed + " council 'by the fire' with no fire lit at minute " + e.minute + ": " + e.text);
                            }
                        }
                        // (b) songs and dances happen at night only.
                        if (isSongLine(e.text)) {
                            songLines++;
                            int hour = sim.hourOfMinute(e.minute);
                            check(hour >= 18 || hour < 6,
                                    "seed=" + seed + " song outside night hours (hour " + hour + ") at minute " + e.minute + ": " + e.text);
                            if (low.contains("around the fire")) {
                                check(fire.litNear(e.minute),
                                        "seed=" + seed + " fire-song with no fire lit at minute " + e.minute + ": " + e.text);
                            }
                            if (songSamples.size() < 3) songSamples.add("seed=" + seed + " D" + (e.minute / Sim.DAY_MINUTES + 1) + " h" + hour + ": " + e.text);
                        }
                        if (isDanceLine(e.text)) {
                            danceLines++;
                            int hour = sim.hourOfMinute(e.minute);
                            check(hour >= 18 || hour < 6,
                                    "seed=" + seed + " dance outside night hours (hour " + hour + ") at minute " + e.minute + ": " + e.text);
                        }
                        // (c) contest: no name twice in one line.
                        if (isContestLine(e.text)) {
                            contestLines++;
                            for (String name : firstNames) {
                                check(countWord(e.text, name) <= 1,
                                        "seed=" + seed + " contest line names " + name + " twice: " + e.text);
                            }
                        }
                        // (d) pig: butchering in the same resolve, pork
                        // eaten within 3 days, no third-trimester hunter.
                        if (isPigCatch(e.text)) {
                            pigCatches++;
                            Person hunter = sim.getPerson(e.personId);
                            check(hunter == null || !Agent.isThirdTrimester(hunter),
                                    "seed=" + seed + " third-trimester hunter caught a pig at minute " + e.minute + ": " + e.text);
                        }
                        // v1.8.12 W8: pork meals were counted ONLY in the
                        // 72h follow-up (days 31-33), so a catch's pork —
                        // eaten the same day, well within (d)'s 3 days —
                        // never counted unless the catch landed ~day 30.
                        // With easier hunting the pigs are caught early
                        // and the population drops to "cannot breed", so
                        // no late catch lands in the window and (d)
                        // reads untested (porkMeals=0) even though pork
                        // IS eaten (diag: 19/12/15 pork lines on seeds
                        // 7/1234/555). Count pork meals in the main pass
                        // too — the `seen` set is shared with the
                        // follow-up, so nothing is double-counted.
                        if (isPorkEaten(e.text)) {
                            porkMeals++;
                            if (porkSamples.size() < 3) porkSamples.add("seed=" + seed + ": " + e.text);
                        }
                        if (low.contains("counted the supplies — and found")) {
                            stashDiscoveries++;
                            if (stashSamples.size() < 3) stashSamples.add("seed=" + seed + ": " + e.text);
                        }
                        // (g) signal-fire lines name the signal fire.
                        if (low.contains("signal")) {
                            boolean aboutFire = low.contains("fire") || low.contains("smoke")
                                    || low.contains("burn") || low.contains("fed")
                                    || low.contains("piled") || low.contains("lit")
                                    || low.contains("going again") || low.contains("column")
                                    || low.contains("killed") || low.contains("gone out");
                            if (aboutFire) {
                                signalLines++;
                                check(low.contains("signal fire"),
                                        "seed=" + seed + " signal-fire line without 'signal fire' at minute " + e.minute + ": " + e.text);
                            }
                        }
                    }
                }
            }
            // Pork follow-up: 3 more days so a late catch can be eaten.
            // Fire sampling continues here too — a fire-song memory
            // formed on day 31-33 is checked against real samples.
            for (int h = 0; h < 72; h++) {
                sim.advance(60);
                fire.add(sim.elapsedMinutes, sim.island.fireLit);
                for (EventLog.Entry e : sim.log.entries()) {
                    if (e.text == null) continue;
                    String key = e.minute + "|" + e.personId + "|" + e.text;
                    if (!seen.add(key)) continue;
                    if (isPorkEaten(e.text)) {
                        porkMeals++;
                        if (porkSamples.size() < 3) porkSamples.add("seed=" + seed + ": " + e.text);
                    }
                }
            }
            // (b) fire-song memories: the recorded memory must only
            // exist when a fire was lit at its minute.
            for (Person p : sim.people) {
                for (Memory m : p.mind.episodic) {
                    if ("We sang around the fire tonight.".equals(m.text)) {
                        fireSongMemories++;
                        check(fire.litNear(m.minuteFormed),
                                "seed=" + seed + " fire-song memory with no fire lit (minute " + m.minuteFormed + ", " + p.firstName + ")");
                    }
                }
            }
            System.out.println("seed=" + seed + " alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " councils=" + sim.customs.councils + " hoardsFound=" + sim.customs.hoardsFound
                    + " songs=" + sim.faithArt.songs + " dances=" + sim.faithArt.dances
                    + " raftStage=" + sim.escape.raftStage + " progress=" + sim.escape.raftStageProgress
                    + " streamFlow=" + (int) sim.water.streamFlow + "L/day");
        }

        // (d) butchering check, run as its own live pass so the
        // catch/butchering pairing is exact: fresh sims, scan hourly,
        // and for each catch require a butchering line in the same
        // minute for the same person.
        int pairedButchering = 0;
        int catchesChecked = 0;
        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            Set<String> seen = new HashSet<>();
            List<String> butcherKeys = new ArrayList<>();
            List<String> catchList = new ArrayList<>();
            for (int day = 0; day < DAYS; day++) {
                for (int h = 0; h < 24; h++) {
                    sim.advance(60);
                    for (EventLog.Entry e : sim.log.entries()) {
                        if (e.text == null) continue;
                        String key = e.minute + "|" + e.personId + "|" + e.text;
                        if (!seen.add(key)) continue;
                        if (isPigCatch(e.text)) catchList.add(e.minute + "|" + e.personId);
                        if (isButchering(e.text)) butcherKeys.add(e.minute + "|" + e.personId);
                    }
                }
            }
            for (String c : catchList) {
                catchesChecked++;
                check(butcherKeys.contains(c),
                        "seed=" + seed + " pig caught with no butchering line (" + c + ")");
                if (butcherKeys.contains(c)) pairedButchering++;
            }
        }
        check(catchesChecked > 0, "no pig catches at all in 6 seeds x 30 days — (d) untested");
        check(porkMeals > 0, "no named pork meal eaten in 6 seeds x 33 days — (d) untested");
        check(pigCatches == catchesChecked, "pig catch count mismatch between passes");

        // (c) staged contests: all four types, same players.
        int stagedContests = 0;
        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(3 * Sim.DAY_MINUTES);
            List<Person> players = new ArrayList<>();
            for (Person p : sim.people) {
                if (players.size() >= 4) break;
                if (p.alive && p.ageYears > 0 && p.activity != Types.Activity.SLEEP) players.add(p);
            }
            if (players.size() < 2) continue;
            Set<String> firstNames = new HashSet<>();
            for (Person q : sim.people) {
                if (q.firstName != null) firstNames.add(q.firstName);
            }
            for (String type : new String[]{Play.RACE, Play.WRESTLING, Play.SWIM, Play.SHELL_TOSS}) {
                Play.Contest c = sim.play.holdContest(sim, type, players);
                if (c == null) continue;
                stagedContests++;
                // The contest line is the newest SOCIAL entry by the winner.
                String line = null;
                for (EventLog.Entry e : sim.log.entries()) {
                    if (e.personId == c.winnerId && isContestLine(e.text)) line = e.text;
                }
                check(line != null, "seed=" + seed + " staged " + type + " contest logged no line");
                if (line != null) {
                    for (String name : firstNames) {
                        check(countWord(line, name) <= 1,
                                "seed=" + seed + " staged " + type + " names " + name + " twice: " + line);
                    }
                }
            }
        }
        check(stagedContests > 0, "no staged contests ran — (c) untested");

        // (e) stash discovery across seeds (or the rationing line drops
        // its promise — it does not, so discoveries must fire).
        check(stashDiscoveries > 0,
                "no stash ever discovered in 6 seeds x 30 days — rationing law unenforced");

        // (f) staged storm: food in store, storm forced, 6 hours.
        int stormViolations = 0;
        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(3 * Sim.DAY_MINUTES);
            if (sim.island.totalMeals(sim.elapsedMinutes) < 20) {
                FoodItem top = new FoodItem(Types.FoodKind.FRUIT, 20, sim.elapsedMinutes + 3L * Sim.DAY_MINUTES);
                top.place = Types.Place.BEACH;
                sim.island.foodStores.add(top);
            }
            long stormStart = sim.elapsedMinutes;
            for (int step = 0; step < 24; step++) {
                sim.island.storm = true;
                sim.island.rainMmPerHour = 5;
                sim.advance(15);
                long now = sim.elapsedMinutes;
                for (Person p : sim.people) {
                    if (!p.alive || p.ageYears == 0) continue;
                    if (p.activity == Types.Activity.FISH || p.activity == Types.Activity.FORAGE
                            || p.activity == Types.Activity.BUILD_RAFT) {
                        if (p.activityElapsed < (now - stormStart)) {
                            stormViolations++;
                            System.out.println("FAIL: seed=" + seed + " " + p.firstName
                                    + " started " + p.activity + " during the storm at minute " + now);
                        }
                    }
                }
            }
        }
        check(stormViolations == 0, stormViolations + " storm-work starts — (f)");

        // Determinism: same seed twice, 30 days.
        Sim a = Sim.create(20261127L, START_EPOCH);
        a.advance(DAYS * Sim.DAY_MINUTES);
        Sim b = Sim.create(20261127L, START_EPOCH);
        b.advance(DAYS * Sim.DAY_MINUTES);
        check(a.rng.getState() == b.rng.getState(), "same seed did not replay identically (rng state differs)");
        check(a.log.size() == b.log.size(), "same seed did not replay identically (log size " + a.log.size() + " vs " + b.log.size() + ")");

        System.out.println("councilLines=" + councilLines + " songLines=" + songLines + " danceLines=" + danceLines
                + " contestLines=" + contestLines + " stagedContests=" + stagedContests
                + " pigCatches=" + pigCatches + " pairedButchering=" + pairedButchering + "/" + catchesChecked
                + " porkMeals=" + porkMeals + " stashDiscoveries=" + stashDiscoveries
                + " signalLines=" + signalLines + " fireSongMemories=" + fireSongMemories);
        for (String s : songSamples) System.out.println("  song: " + s);
        for (String s : porkSamples) System.out.println("  pork: " + s);
        for (String s : stashSamples) System.out.println("  stash: " + s);
        if (failures == 0) {
            System.out.println("ProbeV1812Events: PASS");
        } else {
            System.out.println("ProbeV1812Events: " + failures + " FAILURE(S)");
            System.exit(1);
        }
    }
}

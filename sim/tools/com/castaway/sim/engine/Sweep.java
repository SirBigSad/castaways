package com.castaway.sim.engine;
import java.util.*; import java.util.regex.*; import java.lang.reflect.*;
/** Sweep seed years: runs an island and reports anything that looks wrong. */
public class Sweep {
    static Map<String,int[]> count = new TreeMap<>(); static Map<String,String> example = new HashMap<>();
    static void hit(String kind, String key, String ex) { String k = kind + " | " + key; int[] c = count.get(k); if (c == null) { count.put(k, c = new int[1]); example.put(k, ex); } c[0]++; }
    static String[][] TEXT = {
        {"double-space", "  "}, {"space-before-punct", " [,.;:!?](?![.])"}, {"double-punct", "[,;:]{2}|(?<!\\.)\\.\\.(?!\\.)|[!?]\\.(?!\\.)|\\.,|,\\."},
        {"the-the", "(?i)\\b(the|a|an|and|of|to|in|is|was|with|for|at) \\1\\b"}, {"a-a", "(?i)\\ba an?\\b|\\ban an?\\b"},
        {"a-vowel", "\\b[Aa] [aeio][a-z]"}, {"an-consonant", "\\b[Aa]n [bcdfgjklmnpqrstvwxyz][a-z]"},
        {"null", "\\bnull\\b|NaN|Infinity|undefined"}, {"brace", "[{}\\[\\]<>$@#^*=|\\\\~]"}, {"underscore", "_"},
        {"ALLCAPS", "\\b[A-Z]{4,}\\b"}, {"long-decimal", "\\d\\.\\d{3,}"}, {"negative", "(?<![\\w])-\\d"},
        {"zero-count", "\\b0 [a-z]"}, {"one-plural", "(?<!-)\\b(1|one) (meals|days|fish(es)|people|litres|liters|hours|minutes|weeks|months|years|times|eggs|crabs|logs)\\b"},
        {"'s's", "s's's|'s's"}, {"empty-quote", "\"\"|\" \"|''"}, {"i-lower", "(^| )i( |')"},
        {"dangling", "(?i)\\b(the|a|an|and|of)[.!?]?$"}, {"empty-paren", "\\(\\s*\\)"},
        {"comma-start", "^[,.;: ]"}, {"percent-s", "%[sd]"}, {"day-tail", "\\(Day \\d+\\)"},
    };
    static Pattern[] PT; static Pattern DUP = Pattern.compile("\\b([A-Za-z']{2,}) \\1\\b");
    static Set<String> DUPOK = new HashSet<>(Arrays.asList("had","that","crab","again","very","so","no","on","bye","ha","go","there","now","up","more","higher","round","out","down","yes","one","two","long","far","mine","not","big","you","her","it"));
    static String norm(String t, Sim s) { for (Person p : s.people) if (p.firstName != null) t = t.replace(p.firstName, "N"); return t.replaceAll("\\d+", "#"); }
    static Set<Object> seen;
    static void nan(Object o, String path, int depth) throws Exception {
        if (o == null || depth > 5 || seen.contains(o)) return;
        Class<?> c = o.getClass();
        if (c.isArray()) { if (c.getComponentType() == double.class) { double[] d = (double[]) o; for (int i = 0; i < d.length; i++) if (Double.isNaN(d[i]) || Double.isInfinite(d[i])) hit("NAN", path + "[]", path + "[" + i + "]"); } return; }
        if (!c.getName().startsWith("com.castaway")) { if (o instanceof Collection && depth < 4) { int i = 0; for (Object e : (Collection<?>) o) { if (i++ > 60) break; nan(e, path + "[]", depth + 1); } } return; }
        if (c.isEnum() || o instanceof Sim) { if (!(o instanceof Sim) ) return; }
        seen.add(o);
        for (Class<?> k = c; k != null && k.getName().startsWith("com.castaway"); k = k.getSuperclass()) for (Field f : k.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue; f.setAccessible(true); Object v = f.get(o);
            if (v instanceof Double) { double d = (Double) v; if (Double.isNaN(d) || Double.isInfinite(d)) hit("NAN", path + "." + f.getName(), path + "." + f.getName()); }
            else if (v != null && !(v instanceof Number) && !(v instanceof String) && !(v instanceof Boolean)) nan(v, path + "." + f.getName(), depth + 1);
        }
    }
    static boolean bad(double v) { return Double.isNaN(v) || v < -0.01 || v > 100.01; }
    public static void main(String[] a) throws Exception {
        PT = new Pattern[TEXT.length]; for (int i = 0; i < TEXT.length; i++) PT[i] = Pattern.compile(TEXT[i][1]);
        long seed = Long.parseLong(a[0]); int years = Integer.parseInt(a[1]);
        Sim s = Sim.create(seed, 1_800_000_000_000L); long last = -1; long lines = 0;
        Map<Integer,Integer> lastAge = new HashMap<>();
        for (int day = 0; day < years * 365; day++) for (int hr = 0; hr < 24; hr += 3) {
            try { s.advance(180); } catch (Throwable t) { StackTraceElement[] st = t.getStackTrace(); hit("EXCEPTION", t + " at " + (st.length > 0 ? st[0] : "?"), "day " + day); t.printStackTrace(); return; }
            long now = s.elapsedMinutes; int hour = s.hourOfMinute(now);
            for (EventLog.Entry e : s.log.since(last + 1)) { if (e.minute <= last) continue; lines++;
                String t = e.text; if (t == null || t.isEmpty()) { hit("TEXT empty", e.category, "day " + day); continue; }
                String ex = "d" + (e.minute / 1440 + 1) + " [" + e.category + "] " + t;
                for (int i = 0; i < PT.length; i++) if (PT[i].matcher(t).find()) hit("TEXT " + TEXT[i][0], norm(t, s).length() > 70 ? norm(t, s).substring(0, 70) : norm(t, s), ex);
                Matcher m = DUP.matcher(t); while (m.find()) if (!DUPOK.contains(m.group(1).toLowerCase())) hit("TEXT doubled-word", m.group(1).toLowerCase(), ex);
                char c0 = t.charAt(0); if (Character.isLowerCase(c0)) hit("TEXT lower-start", norm(t, s).substring(0, Math.min(40, norm(t,s).length())), ex);
                char cl = t.charAt(t.length() - 1); if (Character.isLetterOrDigit(cl)) hit("TEXT no-end-punct", e.category, ex);
                if (t.length() > 400) hit("TEXT very-long", e.category, ex);
                Person p = e.personId >= 0 ? s.getPerson(e.personId) : null;
                if (p != null) {
                    if (!p.alive && p.deathMinute >= 0 && e.minute > p.deathMinute + 60 && !"death".equals(e.category) && !"milestone".equals(e.category) && t.startsWith(p.firstName + " ")) hit("LOG about-the-dead-as-actor", e.category, ex + "  (died d" + (p.deathMinute / 1440 + 1) + ")");
                    if (p.departed && p.departedMinute >= 0 && e.minute > p.departedMinute + 60) hit("LOG departed-as-actor", e.category, ex);
                    if (Self.islandBorn(p) && Self.oldWorld(t) && (EventLog.THOUGHT.equals(e.category) || "dream".equals(e.category) || "social".equals(e.category) && t.startsWith(p.firstName + ":"))) hit("LOG island-born old world", e.category, ex);
                    if (p.ageYears < 6 && p.alive && Self.islandBorn(p) && !"birth".equals(e.category) && !"death".equals(e.category) && !"health".equals(e.category)) hit("LOG small-child age " + p.ageYears, e.category, ex);
                    // pronoun: the line names only this person
                    boolean others = false; for (Person q : s.people) if (q.id != p.id && q.firstName != null && t.contains(q.firstName)) others = true;
                    if (!others && t.contains(p.firstName) && !t.contains("\"") && !t.contains(":")) {
                        boolean he = Pattern.compile("\\b(he|his|him|himself)\\b", Pattern.CASE_INSENSITIVE).matcher(t).find(), she = Pattern.compile("\\b(she|her|hers|herself)\\b", Pattern.CASE_INSENSITIVE).matcher(t).find();
                        if (p.female && he && !she || !p.female && she && !he) hit("LOG pronoun", e.category, ex + "  (" + (p.female ? "woman" : "man") + ")");
                    }
                }
                // names of the dead doing things in present-tense social lines
                if ("social".equals(e.category) || "food".equals(e.category)) for (Person q : s.people) if (!q.alive && q.deathMinute >= 0 && e.minute > q.deathMinute + 1440 && t.startsWith(q.firstName + " ")) hit("LOG dead-name-leads-line", e.category, ex + "  (died d" + (q.deathMinute / 1440 + 1) + ")");
            }
            last = now;
            // ---- state
            Set<String> names = new HashSet<>();
            for (Person p : s.people) {
                if (!names.add(p.firstName)) hit("STATE duplicate-name", p.firstName, "day " + day);
                Integer la = lastAge.get(p.id); if (la != null && p.alive && (p.ageYears < la || p.ageYears > la + 1)) hit("STATE age-jump", "", p.firstName + " " + la + "->" + p.ageYears + " day " + day); lastAge.put(p.id, p.ageYears);
                if (!p.alive || p.departed) { if (p.pregnant && !p.departed) hit("STATE gone-but-pregnant", "", p.firstName + " day " + day); continue; }
                String who = p.firstName + " (" + p.ageYears + ") day " + (day + 1) + " " + hour + "h";
                Body b = p.body; double[] v = {b.hunger, b.thirst, b.sleep, b.warmth, b.shelter, b.safety, b.social, b.hygiene, b.comfort, b.energy, b.hydration, b.pain};
                String[] vn = {"hunger","thirst","sleep","warmth","shelter","safety","social","hygiene","comfort","energy","hydration","pain"};
                for (int i = 0; i < v.length; i++) if (bad(v[i])) hit("STATE vital-out-of-range", vn[i], who + " = " + v[i]);
                if (b.coreTempC < 30 || b.coreTempC > 43 || b.heartRate < 25 || b.heartRate > 230 || b.bloodOxygen > 100.01 || b.bloodOxygen < 40 || b.bloodSugar < 15 || b.bloodSugar > 900 || b.bloodVolumeMl < 500 || b.bloodVolumeMl > 7000 || b.systolic < 40 || b.systolic > 260) hit("STATE body-number-implausible-while-alive", "", who + " temp " + b.coreTempC + " hr " + b.heartRate + " o2 " + b.bloodOxygen + " sugar " + b.bloodSugar + " blood " + b.bloodVolumeMl + " sys " + b.systolic);
                if (p.ageYears > 100) hit("STATE very-old", "", who);
                if (p.activity == null) hit("STATE null-activity", "", who);
                boolean away = Escape.isAway(s, p.id);
                if (!away && p.location != null && !s.island.isDiscovered(p.location)) hit("STATE in-undiscovered-place", p.location.name(), who);
                if (p.pregnant && (!p.female || p.ageYears < 14 || p.ageYears > 52)) hit("STATE odd-pregnancy", "", who + " female=" + p.female);
                if (p.partnerId >= 0) { Person q = s.getPerson(p.partnerId);
                    if (q == null) hit("STATE partner-missing", "", who);
                    else { if (q.partnerId != p.id) hit("STATE partner-not-mutual", (q.alive ? "" : "dead ") + (q.departed ? "departed" : ""), who + " -> " + q.firstName + " -> " + q.partnerId);
                        
                        if (p.ageYears < 16) hit("STATE child-has-partner", "", who);
                        if (Math.abs(p.ageYears - q.ageYears) > 30) hit("STATE partner-age-gap>30", "", who + " & " + q.firstName + " " + q.ageYears);
                        if (p.motherId == q.id || p.fatherId == q.id || (p.motherId >= 0 && p.motherId == q.motherId) || (p.fatherId >= 0 && p.fatherId == q.fatherId)) hit("STATE partner-is-close-kin", "", who + " & " + q.firstName); } }
                if (p.married && p.partnerId < 0) hit("STATE married-without-partner", "", who);
                if (p.ageYears < 5 && !away && (p.activity == Types.Activity.HUNT || p.activity == Types.Activity.EXPLORE || p.activity == Types.Activity.FISH || p.activity == Types.Activity.BUILD_SHELTER || p.activity == Types.Activity.MAKE_TOOL || p.activity == Types.Activity.COLLECT_FIREWOOD)) hit("STATE small-child-working", p.activity.name(), who);
                if (p.ageYears < 10 && Outpost.living(p)) hit("STATE child-at-out-camp", "", who);
                if (p.ageYears < 8 && p.location != null && !away && Geography.walkMinutes(Types.Place.BEACH, p.location) > 90) hit("STATE small-child-far-from-camp", p.location.name(), who + " doing " + p.activity);
                if (p.exiled && p.activity == Types.Activity.SOCIALIZE) hit("STATE exile-socialising", "", who);
                if (hour >= 1 && hour <= 3 && !away && p.activity != Types.Activity.SLEEP && p.ageYears < 12 && p.ageYears >= 1) hit("STATE child-awake-at-2am", p.activity.name(), who);
                if (p.babyId >= 0 && s.getPerson(p.babyId) == null) hit("STATE babyId-missing", "", who);
                if (p.ageYears == 0 && p.motherId >= 0) { Person m = s.getPerson(p.motherId); if (m != null && !m.female) hit("STATE mother-is-male", "", who); }
                for (int i = 0; i < p.skills.length; i++) if (bad(p.skills[i])) hit("STATE skill-out-of-range", Types.Skill.values()[i].name(), who + " " + p.skills[i]);
            }
            Island is = s.island;
            if (is.fireFuel < -0.01 || is.fireIntensity < -0.01 || Double.isNaN(is.fireFuel)) hit("STATE fire-negative", "", "day " + day);
            if (is.totalMeals(now) < -0.01 || is.storedWaterLitres(now) < -0.01) hit("STATE stores-negative", "", "day " + day);
            if (is.tempC < 10 || is.tempC > 45 || is.humidity < 0 || is.humidity > 100.01 || is.windKmh < 0 || is.windKmh > 260 || is.rainMmPerHour < 0) hit("STATE weather-implausible", "", "day " + day + " t " + is.tempC + " hum " + is.humidity + " wind " + is.windKmh + " rain " + is.rainMmPerHour);
            for (Types.Resource r : Types.Resource.values()) if (is.resource(r) < -0.01 || Double.isNaN(is.resource(r))) hit("STATE resource-negative", r.name(), "day " + day + " " + is.resource(r));
            if (day % 30 == 0 && hr == 0) { seen = Collections.newSetFromMap(new IdentityHashMap<>()); nan(s, "sim", 0); }
        }
        System.out.println("=== seed " + seed + ", " + years + " years, " + lines + " log lines");
        for (Map.Entry<String,int[]> e : count.entrySet()) System.out.println(String.format("%6d  %s\n          e.g. %s", e.getValue()[0], e.getKey(), example.get(e.getKey())));
    }
}

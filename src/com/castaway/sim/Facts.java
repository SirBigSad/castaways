package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.BodyCondition;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Realism;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.WoundCare;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the live island and turns it into the short words and small
 * shared pieces the v2.0 screens show. Reads only; never changes the sim.
 */
final class Facts {
    private Facts() {}

    static String clock(Sim sim, long minute) {
        int h = sim.hourOfMinute(minute), m = sim.minuteOfMinute(minute);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
    }

    static String weather(Sim sim) {
        if (sim.island.storm) return "storm";
        if (sim.island.rainMmPerHour > 0.2) return "rain";
        return sim.isNight() ? "clear night" : "clear";
    }

    static boolean present(Person p) { return p.alive && !p.departed; }

    /** Tells the drawing kit who is who, so people without a portrait get a drawn figure. */
    /** Minutes at which a new place was found (set on each render). */
    static final java.util.Set<Long> PLACE_FOUND = new java.util.HashSet<>();

    /** The island minute of the current render, for "is walking" checks. */
    static long now = 0;

    static boolean walking(Person p) { return p.alive && !p.departed && now < p.walkingUntil; }

    /**
     * Minutes to add to an island minute so that days turn over at the
     * island's midnight. The engine counts its days from the moment of
     * the wreck, so its "day" changed in the middle of the morning; on
     * screen a day now runs midnight to midnight like anyone's.
     */
    static long dayShift = 0;

    static long day(long minute) { return (minute + dayShift) / Sim.DAY_MINUTES; }

    static long today(Sim sim) { return day(sim.elapsedMinutes); }

    static void noteFaces(Sim sim) {
        now = sim.elapsedMinutes;
        dayShift = ((sim.minuteOfDay() - now % Sim.DAY_MINUTES) % Sim.DAY_MINUTES + Sim.DAY_MINUTES) % Sim.DAY_MINUTES;
        PLACE_FOUND.clear();
        for (long m : sim.island.discoveredMinute) if (m > 0) PLACE_FOUND.add(m);
        for (Person p : sim.people) Ui.HINTS.put(p.firstName, new int[]{p.female ? 1 : 0, p.ageYears});
    }

    static boolean asleep(Person p) { return p.activity == Types.Activity.SLEEP; }

    static String place(Types.Place p) {
        switch (p) {
            case BEACH: return "Beach";
            case COVE: return "Hidden cove";
            case FAR_BEACH: return "Far beach";
            case OLD_SETTLEMENT: return "Old settlement";
            case FALLS: return "Waterfall";
            case SIGNAL_POINT: return "Signal point";
            case DEEP_JUNGLE: return "Deep jungle";
            default:
                String s = p.name().toLowerCase().replace('_', ' ');
                return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
    }

    static String at(Person p) {
        if (walking(p)) return "On the way to the " + place(p.location).toLowerCase();
        if (p.activity == Types.Activity.TEND_FIRE || p.activity == Types.Activity.MAKE_FIRE
                || p.activity == Types.Activity.COOK) return "At the fire";
        String n = place(p.location).toLowerCase();
        Types.Place l = p.location;
        String prep = l == Types.Place.BEACH || l == Types.Place.FAR_BEACH || l == Types.Place.HILLTOP
                || l == Types.Place.CLIFFS || l == Types.Place.BIRD_ROCKS || l == Types.Place.HIGH_PEAK
                || l == Types.Place.NORTH_REEF || l == Types.Place.ISLET ? "On the "
                : l == Types.Place.JUNGLE || l == Types.Place.DEEP_JUNGLE || l == Types.Place.VALLEY
                || l == Types.Place.MANGROVE || l == Types.Place.CAVE || l == Types.Place.CRATER
                || l == Types.Place.SWAMP || l == Types.Place.BAMBOO_GROVE || l == Types.Place.IRONWOOD_STAND
                || l == Types.Place.SEA_CAVES ? "In the " : "At the ";
        return prep + n;
    }

    static String doing(Person p) {
        if (p.ageYears == 0 && p.motherId >= 0) return p.activity == Types.Activity.SLEEP ? "Asleep" : "In someone's arms";
        if (walking(p) && p.activity != Types.Activity.SLEEP) return "Walking";
        switch (p.activity) {
            case SLEEP: return "Asleep";
            case REST: return "Resting";
            case EAT: return "Eating";
            case DRINK: return "Drinking";
            case FORAGE: return "Foraging";
            case FISH: return "Fishing";
            case COLLECT_WATER: return "Fetching water";
            case COLLECT_FIREWOOD: return "Gathering firewood";
            case MAKE_FIRE: return "Starting a fire";
            case TEND_FIRE: return "Tending the fire";
            case BUILD_SHELTER: return "Building shelter";
            case COOK: return "Cooking";
            case EXPLORE: return "Exploring";
            case HUNT: return "Hunting";
            case GATHER_HERBS: return "Gathering herbs";
            case MAKE_TOOL: return "Making a tool";
            case MAINTAIN: return "Mending things";
            case SOCIALIZE: return "Talking";
            case COMFORT: return "Comforting someone";
            case ARGUE: return "Arguing";
            case SWIM: return "Swimming";
            case CLIMB: return "Climbing";
            case CARE_FOR_BABY: return "Minding the baby";
            case GIVE_BIRTH: return "In labour";
            case WITHDRAWN: return "Keeping apart";
            case TEACH: return "Teaching";
            case LEAD: return "Organising the camp";
            case BUILD_COLLECTOR: return "Rigging a rain catcher";
            case DIG_LATRINE: return "Digging a latrine";
            case TEND_WOUND: return "Tending a wound";
            case TREAT_TOOTH: return "Seeing to a tooth";
            case MAKE_CLOTHES: return "Weaving clothes";
            case DRY_FOOD: return "Drying food";
            case MAKE_SALT: return "Making salt";
            case PLANT_TREE: return "Planting a tree";
            case BUILD_RAFT: return "Building a raft";
            case WATCH_SEA: return "Watching the sea";
            case TEND_SIGNAL_FIRE: return "Tending the signal fire";
            case MAKE_SOS: return "Laying out an SOS";
            case TEND_FARM: return "Working the garden";
            default: return "Taking a moment";
        }
    }

    static String age(Person p) {
        if (p.ageYears >= 1) return String.valueOf(p.ageYears);
        int months = p.ageDays / 30;
        return months >= 1 ? months + " mo" : Math.max(0, p.ageDays) + " d";
    }

    /** The condition most worth naming, or null when the person is well. */
    static BodyCondition worst(Person p) {
        BodyCondition best = null;
        for (BodyCondition c : p.body.conditions) {
            if (c.type == Types.ConditionType.GRIEF) continue;
            if (WoundCare.isInsectBite(c)) continue;
            boolean minor = c.type == Types.ConditionType.SUNBURN || c.type == Types.ConditionType.BLISTER
                    || c.type == Types.ConditionType.BRUISE || c.type == Types.ConditionType.BITE;
            if (c.severity < (minor ? 35 : 12)) continue;
            if (best == null || c.severity > best.severity) best = c;
        }
        return best;
    }

    static String conditionName(BodyCondition c) {
        String s;
        switch (c.type) {
            case CUT: s = "Cut"; break;
            case FRACTURE: s = "Broken"; break;
            case SPRAIN: s = "Sprained"; break;
            case BURN: s = "Burned"; break;
            case FOOD_POISONING: return "Food poisoning";
            case DEHYDRATION: return "Dehydrated";
            case STARVATION: return "Starving";
            case HYPOTHERMIA: return "Dangerously cold";
            case HEATSTROKE: return "Heatstroke";
            case ILLNESS: return "Ill";
            case FEVER: return "Fever";
            case EXHAUSTION: return "Exhausted";
            case CHILDBIRTH: return "Recovering from birth";
            case NICOTINE_WITHDRAWAL: case WITHDRAWAL: return "In withdrawal";
            case ASTHMA_ATTACK: return "Asthma attack";
            case ALLERGIC_REACTION: return "Allergic reaction";
            case DIABETIC_CRISIS: return "Diabetic crisis";
            case RED_TIDE_POISONING: return "Shellfish poisoning";
            case SALT_DEFICIENCY: return "Short of salt";
            default:
                s = c.type.name().toLowerCase().replace('_', ' ');
                return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
        return c.part == null ? s : s + " " + c.part.displayName;
    }

    /** {text, foreground, background} for the one status a person card shows. */
    static Object[] status(Sim sim, Person p) {
        if (!p.alive) return new Object[]{"Died day " + (Facts.day(p.deathMinute) + 1), Ui.SUB, Ui.RAISED};
        if (p.departed) return new Object[]{"Left the island", Ui.SUB, Ui.RAISED};
        BodyCondition c = worst(p);
        if (c != null) {
            boolean bad = c.severity >= 60;
            return new Object[]{conditionName(c), bad ? Ui.RED : Ui.AMBER, bad ? Ui.RED_BG : Ui.AMBER_BG};
        }
        if (p.body.hunger < 20) return new Object[]{"Hungry", Ui.AMBER, Ui.AMBER_BG};
        if (p.body.thirst < 20) return new Object[]{"Thirsty", Ui.AMBER, Ui.AMBER_BG};
        Person m = mourned(sim, p);
        if (m != null) return new Object[]{"Grieving", Ui.VIOLET_TEXT, Ui.VIOLET_BG};
        if (p.pregnant && p.alive) return new Object[]{"Expecting", Ui.GREEN, Ui.GREEN_BG};
        if (p.motherId >= 0 && p.ageYears < 2) return new Object[]{"Born here", Ui.BLUE, Ui.BLUE_BG};
        return new Object[]{doing(p), Ui.SUB, Ui.RAISED};
    }

    static boolean needsCare(Sim sim, Person p) {
        if (!present(p)) return false;
        return worst(p) != null || p.body.hunger < 20 || p.body.thirst < 20
                || mourned(sim, p) != null || p.body.overallHealth() < 50;
    }

    static Person mourned(Sim sim, Person p) {
        try { return Realism.mourned(sim, p); } catch (Exception e) { return null; }
    }

    static Person byId(Sim sim, int id) {
        if (id < 0) return null;
        for (Person p : sim.people) if (p.id == id) return p;
        return null;
    }

    // ------------------------------------------------------------- the feed

    /** How much an entry matters to someone glancing at the day (0 = leave out). */
    static int weightOf(EventLog.Entry e) {
        String c = e.category;
        if (EventLog.DEATH.equals(c) || EventLog.BIRTH.equals(c)) return 100;
        if (EventLog.DEPARTURE.equals(c)) return 80;
        if (EventLog.MILESTONE.equals(c)) {
            String t = e.text;
            if (t.contains("birthday") || t.contains("eclipse") || t.contains("The sea gave")) return 30;
            if (t.contains("baby") || t.contains("first step") || t.contains("first word")
                    || t.contains("is the camp's")) return 50;
            return 66; // weddings, arrivals, firsts: worth a line, below a death or a birth
        }
        if (EventLog.FACTION.equals(c)) return e.text.contains("has joined") ? 40 : 66;
        if (EventLog.DISCOVERY.equals(c)) {
            // A new place is news; a shoe on the beach is not.
            if (PLACE_FOUND.contains(e.minute)) return 72;
            return e.text.contains("ruins") || e.text.contains("wreck") ? 50 : 35;
        }
        if (EventLog.HEALTH.equals(c)) {
            String t = e.text;
            if (t.contains("insect") || t.contains("bites")) return 0;
            boolean grave = t.contains("broke") || t.contains("fracture") || t.contains("fever")
                    || t.contains("collapsed") || t.contains("infect") || t.contains("unconscious")
                    || t.contains("labour") || t.contains("attack") || t.contains("poison")
                    || t.contains("bitten by") || t.contains("nearly drowned") || t.contains("dying");
            if (t.contains("wash") || t.contains("bath") || t.contains("scrub") || t.contains("rinse")) return 20;
            return grave ? 65 : 45;
        }
        if (EventLog.FIRE.equals(c)) return 55;
        if (EventLog.MORAL.equals(c)) return 55;
        if (EventLog.SHELTER.equals(c)) return 50;
        if (EventLog.FOOD.equals(c)) return 40;
        if (EventLog.WEATHER.equals(c)) return e.personId >= 0 ? 0 : 35;
        if (EventLog.SOCIAL.equals(c)) return 35;
        if (EventLog.WATER.equals(c) || EventLog.CRAFT.equals(c) || EventLog.SKILL.equals(c)) return 25;
        if (EventLog.DAILY.equals(c)) return 0;
        return 1; // thoughts, dreams, talk and small moments: only under "Everything"
    }

    /** {mark, foreground, background} for an entry's badge. */
    static Object[] badge(String c) {
        if (EventLog.DEATH.equals(c)) return new Object[]{"LOSS", Ui.VIOLET_TEXT, Ui.VIOLET_BG};
        if (EventLog.BIRTH.equals(c)) return new Object[]{"BORN", Ui.GREEN, Ui.GREEN_BG};
        if (EventLog.HEALTH.equals(c)) return new Object[]{"HEALTH", Ui.GREEN, Ui.GREEN_BG};
        if (EventLog.FIRE.equals(c)) return new Object[]{"FIRE", Ui.AMBER, Ui.AMBER_BG};
        if (EventLog.FOOD.equals(c)) return new Object[]{"FOOD", Ui.GREEN, Ui.GREEN_BG};
        if (EventLog.WATER.equals(c)) return new Object[]{"WATER", Ui.BLUE, Ui.BLUE_BG};
        if (EventLog.WEATHER.equals(c)) return new Object[]{"SKY", Ui.BLUE, Ui.BLUE_BG};
        if (EventLog.DISCOVERY.equals(c)) return new Object[]{"FIND", Ui.BLUE, Ui.BLUE_BG};
        if (EventLog.SOCIAL.equals(c) || EventLog.FACTION.equals(c) || EventLog.MORAL.equals(c))
            return new Object[]{"CAMP", Ui.VIOLET_TEXT, Ui.VIOLET_BG};
        if (EventLog.SHELTER.equals(c)) return new Object[]{"HOME", Ui.GREEN, Ui.GREEN_BG};
        if (EventLog.MILESTONE.equals(c)) return new Object[]{"MARK", Ui.AMBER, Ui.AMBER_BG};
        if (EventLog.DEPARTURE.equals(c)) return new Object[]{"SEA", Ui.BLUE, Ui.BLUE_BG};
        if (EventLog.DIALOGUE.equals(c)) return new Object[]{"TALK", Ui.SUB, Ui.RAISED};
        if (EventLog.THOUGHT.equals(c) || EventLog.DREAM.equals(c)) return new Object[]{"MIND", Ui.VIOLET_TEXT, Ui.VIOLET_BG};
        if (EventLog.CRAFT.equals(c) || EventLog.SKILL.equals(c)) return new Object[]{"WORK", Ui.SUB, Ui.RAISED};
        return new Object[]{"LIFE", Ui.SUB, Ui.RAISED};
    }

    /** The newest entries worth showing since {@code fromMinute}, newest first. */
    static List<EventLog.Entry> highlights(Sim sim, long fromMinute, int max, int minWeight, int personId) {
        List<EventLog.Entry> all = sim.log.since(Math.max(0, fromMinute));
        List<EventLog.Entry> out = new ArrayList<>();
        String first = null;
        if (personId >= 0) { Person p = byId(sim, personId); first = p == null ? null : p.firstName; }
        for (int i = all.size() - 1; i >= 0 && out.size() < max; i--) {
            EventLog.Entry e = all.get(i);
            if (weightOf(e) < minWeight) continue;
            if (personId >= 0 && e.personId != personId && (first == null || !e.text.contains(first))) continue;
            out.add(e);
        }
        return out;
    }

    /** Splits "A sentence. The rest." into the two lines a feed row shows. */
    static String[] split(String text) {
        String t = text.replaceAll("\\s*\\(Day \\d+\\)\\s*$", "").trim();
        int cut = -1;
        for (int i = 20; i < t.length() - 2; i++) {
            char ch = t.charAt(i);
            if ((ch == '.' || ch == '!' || ch == '?') && t.charAt(i + 1) == ' ') { cut = i + 1; break; }
        }
        if (cut < 0) return new String[]{t, null};
        return new String[]{t.substring(0, cut).trim(), t.substring(cut).trim()};
    }

    /** One line of a feed: an entry, plus how many near-identical ones it stands for. */
    static final class Row {
        final EventLog.Entry e;
        int count = 1;
        final List<String> also = new ArrayList<>();
        Row(EventLog.Entry e) { this.e = e; }
    }

    /**
     * Folds together entries that say the same thing about different
     * people on the same day ("X ate some of the stores that tasted off"),
     * so ten lines of the same news read as one.
     */
    static List<Row> merged(Sim sim, List<EventLog.Entry> in) {
        List<String> names = new ArrayList<>();
        for (Person p : sim.people) if (!names.contains(p.firstName)) names.add(p.firstName);
        java.util.Map<String, Row> seen = new java.util.HashMap<>();
        List<Row> out = new ArrayList<>();
        for (EventLog.Entry e : in) {
            String t = e.text;
            for (String n : names) if (t.contains(n)) t = t.replace(n, "{p}");
            t = t.replaceAll("\\d+", "#");
            String key = e.category + "|" + (Facts.day(e.minute)) + "|" + t;
            Row r = seen.get(key);
            if (r == null || weightOf(e) >= 80) {
                r = new Row(e);
                seen.put(key, r);
                out.add(r);
            } else {
                r.count++;
                Person who = byId(sim, e.personId);
                Person first = byId(sim, r.e.personId);
                if (who != null && (first == null || who.id != first.id) && !r.also.contains(who.firstName)) {
                    r.also.add(who.firstName);
                }
            }
        }
        return out;
    }

    static View feedRow(Context c, Sim sim, Row row, boolean last) {
        View v = feedRow(c, sim, row.e, last, row.count, row.also);
        return v;
    }

    static View feedRow(Context c, Sim sim, EventLog.Entry e, boolean last) {
        return feedRow(c, sim, e, last, 1, null);
    }

    /** One line of the ledger: the time, what happened, and a tag for its kind. */
    static View feedRow(Context c, Sim sim, EventLog.Entry e, boolean last, int count, List<String> also) {
        LinearLayout wrap = Ui.col(c);
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.TOP);
        r.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        TextView time = Ui.text(c, count > 1 ? "\u00d7" + count : clock24(sim, e.minute), 15,
                count > 1 ? Ui.BLUE : Ui.SUB, Ui.W_SEMI);
        r.addView(time, Ui.lp(Ui.dp(c, 48), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout mid = Ui.col(c);
        String[] parts = split(e.text);
        if (count > 1) {
            parts[1] = also != null && !also.isEmpty()
                    ? "Also " + join(also) + "." : "Happened " + count + " times that day.";
        }
        mid.addView(Ui.lines(Ui.text(c, parts[0], 15, Ui.TEXT, Ui.W_REGULAR), 4));
        if (parts[1] != null) {
            LinearLayout.LayoutParams p = Ui.fill();
            p.topMargin = Ui.dp(c, 2);
            mid.addView(Ui.lines(Ui.text(c, parts[1], 14, Ui.SUB, Ui.W_REGULAR), 2), p);
        }
        LinearLayout.LayoutParams mp = Ui.weight();
        mp.rightMargin = Ui.dp(c, 10);
        r.addView(mid, mp);
        Object[] b = badge(e.category);
        String mark = (String) b[0];
        r.addView(Ui.chip(c, mark.charAt(0) + mark.substring(1).toLowerCase(java.util.Locale.US), (Integer) b[1], (Integer) b[2]));
        wrap.addView(r);
        if (!last) wrap.addView(Ui.rule(c, false));
        return wrap;
    }

    /** "09:15": the ledger's clock, always five characters wide. */
    static String clock24(Sim sim, long minute) {
        return String.format(java.util.Locale.US, "%02d:%02d", sim.hourOfMinute(minute), sim.minuteOfMinute(minute));
    }

    static String join(List<String> names) {
        if (names.isEmpty()) return "";
        if (names.size() == 1) return names.get(0);
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(names.size(), 4);
        for (int i = 0; i < shown; i++) {
            if (i > 0) sb.append(i == shown - 1 && names.size() <= 4 ? " and " : ", ");
            sb.append(names.get(i));
        }
        if (names.size() > 4) sb.append(" and ").append(names.size() - 4).append(" more");
        return sb.toString();
    }

    static boolean fireWentOut(EventLog.Entry e) {
        if (!EventLog.FIRE.equals(e.category)) return false;
        String t = e.text;
        return t.contains("gone out") || t.contains("fire is out") || t.contains("No fire now")
                || t.contains("fire died");
    }

    // -------------------------------------------------------- conversations

    private static final Pattern LINE = Pattern.compile("([A-Z][\\p{L}' -]{0,24}?): \"([^\"]+)\"");

    /** The newest spoken exchange since {@code fromMinute} (involving {@code first}, if given), or null. */
    static EventLog.Entry lastTalk(Sim sim, long fromMinute, String first) {
        List<EventLog.Entry> all = sim.log.since(Math.max(0, fromMinute));
        for (int i = all.size() - 1; i >= 0; i--) {
            EventLog.Entry e = all.get(i);
            if (!EventLog.DIALOGUE.equals(e.category)) continue;
            if (first != null && !e.text.contains(first + ":")) continue;
            Matcher m = LINE.matcher(e.text);
            int n = 0;
            while (m.find()) n++;
            if (n >= 2) return e;
        }
        return null;
    }

    /** A chat-style card for one exchange. {@code me} speaks on the right, in coral. */
    static View talkCard(Context c, CodexNav nav, Sim sim, EventLog.Entry e, String me) {
        LinearLayout card = Ui.card(c, 20, 16);
        Matcher m = LINE.matcher(e.text);
        List<String[]> said = new ArrayList<>();
        while (m.find() && said.size() < 4) said.add(new String[]{m.group(1).trim(), m.group(2)});
        if (said.isEmpty()) return card;
        String right = me != null ? me : (said.size() > 1 ? said.get(1)[0] : "");
        List<String> names = new ArrayList<>();
        boolean firstRow = true;
        for (String[] s : said) {
            if (!names.contains(s[0])) names.add(s[0]);
            boolean mine = s[0].equals(right);
            LinearLayout r = Ui.row(c);
            r.setGravity(Gravity.BOTTOM | (mine ? Gravity.END : Gravity.START));
            View face = Ui.face(c, portrait(nav, sim, s[0]), s[0], 28, 0, false);
            TextView bubble = Ui.text(c, s[1], 15, Ui.TEXT, Ui.W_REGULAR);
            bubble.setBackground(Ui.round(mine ? Ui.BLUE_BG : Ui.RAISED, 18, c));
            bubble.setPadding(Ui.dp(c, 13), Ui.dp(c, 9), Ui.dp(c, 13), Ui.dp(c, 9));
            bubble.setMaxWidth(Ui.dp(c, 250));
            LinearLayout.LayoutParams bp = Ui.wrap();
            if (mine) { bp.rightMargin = Ui.dp(c, 8); r.addView(bubble, bp); r.addView(face); }
            else { bp.leftMargin = Ui.dp(c, 8); r.addView(face); r.addView(bubble, bp); }
            LinearLayout.LayoutParams rp = Ui.fill();
            if (!firstRow) rp.topMargin = Ui.dp(c, 10);
            firstRow = false;
            card.addView(r, rp);
        }
        String who = names.size() >= 2 ? names.get(0) + " and " + names.get(1) : names.get(0);
        long ago = Facts.today(sim) - Facts.day(e.minute);
        TextView foot = Ui.text(c, who + " \u00b7 " + (ago == 1 ? "yesterday, " : ago > 1 ? ago + " days ago, " : "")
                + clock(sim, e.minute), 12, Ui.SUB, Ui.W_REGULAR);
        foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = Ui.fill();
        fp.topMargin = Ui.dp(c, 10);
        card.addView(foot, fp);
        return card;
    }

    static Bitmap portrait(CodexNav nav, Sim sim, String firstName) {
        for (Person p : sim.people) if (p.firstName.equals(firstName)) return nav.portraitFor(p.fullName());
        return null;
    }
}

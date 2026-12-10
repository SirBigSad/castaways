package com.castaway.sim;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.DailyRecord;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Units;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Stats dashboard (design doc 5.10, mockup 08): one chart card per
 * island series over time, range chips, and a Records card. NEW screen
 * for v1.8.11 — no Stats screen, chart, range chip, or Records card
 * existed before (V1811-GAP.md row 5.10).
 *
 * <p>Every number comes from the landed engine recording (chunk L):
 * {@code sim.dailyRecords} — one {@link DailyRecord} per completed
 * day, island rows kept forever. The charts are
 * {@link CodexWidgets#trendChart}, which draws its own
 * "Not enough days yet" line for an empty or single-value series, so
 * this file adds no empty state of its own. Records are derived here:
 * longest survivor from {@code sim.people}, worst day and most
 * discoveries in a day from a scan of {@code sim.log} — death and
 * discovery are permanent log categories, never archived away, so the
 * scan covers all history. Nothing is invented: a record with no data
 * behind it shows "—".
 *
 * <p>Range state lives in a static field, like the roster's sort and
 * filter, so it survives the app's 10 s full-page rebuild; tapping a
 * range chip stores the selection and calls {@code nav.refresh()}.
 * "Today" is the latest recorded day's row only, shown as key numbers
 * with no chart (there is only one point). Day chips in a card's
 * Replay row jump to that day in Replay; the day passed to
 * {@code nav.go} is the 0-based {@link DailyRecord#day}, the same key
 * {@link Sim#dayRecap(int)} takes, while the chip label is 1-based
 * ("D1" is day 0).
 *
 * <p>Read-only: no sim mutation, no RNG. All colours, spacing, and
 * fonts come from {@link CodexTheme}; water is shown in gallons via
 * {@link Units#gallons} for the key number and charted in litres.
 * The mockup's dashed critical line on the water chart is not drawn:
 * {@code trendChart} draws one line only and this chunk owns no other
 * file, so there is nowhere to add a second line.
 */
public final class CodexStats {

    private CodexStats() {}

    /** PAGE_REPLAY = 103: new page kind, owned by the shell chunk —
     *  no CodexNav.PAGE_REPLAY constant exists yet (same arrangement
     *  as the Stats/Replay category cards in CodexCodex). */
    private static final int PAGE_REPLAY = 103;

    public static final String RANGE_TODAY = "Today";
    public static final String RANGE_7_DAYS = "7 days";
    public static final String RANGE_ALL = "All";

    private static final String[] RANGES = { RANGE_TODAY, RANGE_7_DAYS, RANGE_ALL };

    /** Selected range; "7 days" is the mockup's selected chip. */
    private static String range = RANGE_7_DAYS;

    /** Replay row: at most this many day chips per card. */
    private static final int MAX_REPLAY_CHIPS = 14;

    private static final int SERIES_POPULATION = 0;
    private static final int SERIES_AVG_HEALTH = 1;
    private static final int SERIES_WATER = 2;
    private static final int SERIES_FOOD = 3;
    private static final int SERIES_MORALE = 4;

    public static void render(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();

        TextView title = new TextView(ctx);
        title.setText("Stats");
        CodexTheme.setFace(title, CodexTheme.title(ctx));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(title);

        content.addView(rangeRow(nav));

        List<DailyRecord> visible = visibleRows(sim);
        boolean todayOnly = RANGE_TODAY.equals(range);

        content.addView(chartCard(nav, ctx, "Population", visible, SERIES_POPULATION,
                latestPopulation(visible), CodexTheme.TEXT_PRIMARY, todayOnly));
        content.addView(chartCard(nav, ctx, "Average health", visible, SERIES_AVG_HEALTH,
                latestAvgHealth(visible), CodexTheme.STAT_HEALTH, todayOnly));
        content.addView(chartCard(nav, ctx, "Water stock", visible, SERIES_WATER,
                latestWater(visible), CodexTheme.STAT_WATER, todayOnly));
        content.addView(chartCard(nav, ctx, "Food", visible, SERIES_FOOD,
                latestFood(visible), CodexTheme.STAT_FOOD, todayOnly));
        content.addView(chartCard(nav, ctx, "Morale", visible, SERIES_MORALE,
                latestMorale(visible), CodexTheme.STAT_ENERGY, todayOnly));

        content.addView(recordsCard(ctx, sim));
    }

    // ------------------------------------------------------------ range chips

    /** "Today" / "7 days" / "All"; the active chip reads ember, the
     *  same selected-chip treatment the roster filter row uses. */
    private static HorizontalScrollView rangeRow(final CodexNav nav) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (final String label : RANGES) {
            TextView chip = CodexWidgets.chip(ctx, label, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    range = label;
                    nav.refresh();
                }
            });
            if (label.equals(range)) {
                chip.setTextColor(CodexTheme.ACCENT_EMBER);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chip.setLayoutParams(lp);
            row.addView(chip);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(row);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** The island rows the selected range covers, oldest first.
     *  Today is the latest row only; 7 days is the last 7 rows; All is
     *  every row. A copy, so callers never touch the live list. */
    private static List<DailyRecord> visibleRows(Sim sim) {
        List<DailyRecord> all = sim.dailyRecords == null
                ? new ArrayList<DailyRecord>()
                : new ArrayList<DailyRecord>(sim.dailyRecords);
        if (RANGE_TODAY.equals(range)) {
            List<DailyRecord> one = new ArrayList<DailyRecord>();
            if (!all.isEmpty()) {
                one.add(all.get(all.size() - 1));
            }
            return one;
        }
        if (RANGE_7_DAYS.equals(range) && all.size() > 7) {
            return new ArrayList<DailyRecord>(all.subList(all.size() - 7, all.size()));
        }
        return all;
    }

    // ------------------------------------------------------------ chart cards

    /** One chart card: title + latest value as the key number, the
     *  trend chart (omitted for "Today", which has a single point),
     *  and a Replay row of day chips for the visible days. */
    private static LinearLayout chartCard(final CodexNav nav, Context ctx, String title,
            List<DailyRecord> visible, int series, String latestValue, int color,
            boolean todayOnly) {
        LinearLayout card = CodexWidgets.entryCard(ctx);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView label = new TextView(ctx);
        label.setText(title.toUpperCase(Locale.US));
        CodexTheme.setFace(label, CodexTheme.label(ctx));
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        label.setTextColor(CodexTheme.TEXT_MUTED);
        label.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        label.setLayoutParams(labelParams);
        header.addView(label);
        header.addView(CodexWidgets.keyNumber(ctx, latestValue, color));
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        headerParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        header.setLayoutParams(headerParams);
        card.addView(header);

        if (!todayOnly) {
            // Fewer than 2 points: trendChart draws its own
            // "Not enough days yet" line; no second empty state here.
            card.addView(CodexWidgets.trendChart(ctx, seriesValues(visible, series), color));
        }

        if (!visible.isEmpty()) {
            card.addView(replayRow(nav, ctx, visible));
        }
        return card;
    }

    /** The series values for the visible days, in day order. Water
     *  charts in litres (the key number above it is in gallons). */
    private static float[] seriesValues(List<DailyRecord> visible, int series) {
        float[] values = new float[visible.size()];
        for (int i = 0; i < visible.size(); i++) {
            DailyRecord r = visible.get(i);
            switch (series) {
                case SERIES_POPULATION:
                    values[i] = r.population;
                    break;
                case SERIES_AVG_HEALTH:
                    values[i] = (float) r.avgHealth;
                    break;
                case SERIES_WATER:
                    values[i] = (float) r.waterLitres;
                    break;
                case SERIES_FOOD:
                    values[i] = (float) r.foodMeals;
                    break;
                case SERIES_MORALE:
                default:
                    values[i] = (float) r.avgMorale;
                    break;
            }
        }
        return values;
    }

    /** "Replay" label + tappable day chips (D1-based) for the visible
     *  days — the last 14 when the range holds more — most recent
     *  last. Tapping one opens that day in Replay. */
    private static View replayRow(final CodexNav nav, Context ctx, List<DailyRecord> visible) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(ctx);
        label.setText("Replay");
        CodexTheme.setFace(label, CodexTheme.label(ctx));
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        label.setTextColor(CodexTheme.TEXT_MUTED);
        label.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        label.setLayoutParams(labelParams);
        row.addView(label);

        int start = Math.max(0, visible.size() - MAX_REPLAY_CHIPS);
        for (int i = start; i < visible.size(); i++) {
            final DailyRecord dayRow = visible.get(i);
            TextView chip = CodexWidgets.chip(ctx, "D" + (dayRow.day + 1),
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            // 0-based day: the same key Sim.dayRecap takes.
                            nav.go(PAGE_REPLAY, dayRow.day);
                        }
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chip.setLayoutParams(lp);
            row.addView(chip);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(row);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        scrollParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        scroll.setLayoutParams(scrollParams);
        return scroll;
    }

    // --------------------------------------------------------- latest values

    private static DailyRecord latest(List<DailyRecord> visible) {
        return visible.isEmpty() ? null : visible.get(visible.size() - 1);
    }

    private static String latestPopulation(List<DailyRecord> visible) {
        DailyRecord r = latest(visible);
        return r == null ? "—" : String.valueOf(r.population);
    }

    private static String latestAvgHealth(List<DailyRecord> visible) {
        DailyRecord r = latest(visible);
        return r == null ? "—" : Math.round(r.avgHealth) + "%";
    }

    /** Key number in gallons; the chart above it is in litres. */
    private static String latestWater(List<DailyRecord> visible) {
        DailyRecord r = latest(visible);
        return r == null ? "—" : Units.gallons(r.waterLitres);
    }

    private static String latestFood(List<DailyRecord> visible) {
        DailyRecord r = latest(visible);
        return r == null ? "—" : String.valueOf(Math.round(r.foodMeals));
    }

    private static String latestMorale(List<DailyRecord> visible) {
        DailyRecord r = latest(visible);
        return r == null ? "—" : Math.round(r.avgMorale) + "%";
    }

    // ------------------------------------------------------------ records card

    /** Longest survivor, worst day, most discoveries in a day — all
     *  derived from live data, never invented. */
    private static LinearLayout recordsCard(Context ctx, Sim sim) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.sectionHeader(ctx, "Records"));
        card.addView(recordRow(ctx, "Longest survivor", longestSurvivor(sim)));
        card.addView(recordRow(ctx, "Worst day", worstDay(sim)));
        card.addView(recordRow(ctx, "Most finds in a day", mostDiscoveriesDay(sim)));
        return card;
    }

    private static LinearLayout recordRow(Context ctx, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView labelView = new TextView(ctx);
        labelView.setText(label);
        CodexTheme.setFace(labelView, CodexTheme.body(ctx));
        labelView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        labelView.setTextColor(CodexTheme.TEXT_PRIMARY);
        labelView.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(labelView);
        TextView valueView = new TextView(ctx);
        valueView.setText(value);
        CodexTheme.setFace(valueView, CodexTheme.data(ctx));
        valueView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        valueView.setTextColor(CodexTheme.TEXT_PRIMARY);
        row.addView(valueView);
        return row;
    }

    /** Max days survived over everyone on the island; first name +
     *  "N days". Ties keep the first person in roster order. Days
     *  survived is the roster's rule: founders count from the sim
     *  clock to death / departure / now, island-born babies from
     *  their age in days. */
    private static String longestSurvivor(Sim sim) {
        Person best = null;
        int bestDays = -1;
        for (Person p : sim.people) {
            int days = daysSurvived(sim, p);
            if (days > bestDays) {
                bestDays = days;
                best = p;
            }
        }
        if (best == null) {
            return "—";
        }
        return best.firstName + " · " + bestDays + (bestDays == 1 ? " day" : " days");
    }

    private static int daysSurvived(Sim sim, Person p) {
        if (p.motherId >= 0) {
            return p.ageYears * 365 + p.ageDays;
        }
        long endMinute;
        if (p.departed && p.departedMinute >= 0) {
            endMinute = p.departedMinute;
        } else if (!p.alive && p.deathMinute >= 0) {
            endMinute = p.deathMinute;
        } else {
            endMinute = sim.elapsedMinutes;
        }
        return (int) (endMinute / Sim.DAY_MINUTES) + 1;
    }

    /** The day with the most deaths. Counts EventLog "death" entries
     *  per day; ties go to the earliest day. "—" when nobody has
     *  died yet. */
    private static String worstDay(Sim sim) {
        int[] best = bestDayByCategory(sim, EventLog.DEATH);
        if (best == null) {
            return "—";
        }
        return "Day " + (best[0] + 1) + " · " + best[1];
    }

    /** The day with the most discoveries. Counts EventLog "discovery"
     *  entries per day; ties go to the earliest day. "—" when nothing
     *  has been discovered yet. */
    private static String mostDiscoveriesDay(Sim sim) {
        int[] best = bestDayByCategory(sim, EventLog.DISCOVERY);
        if (best == null) {
            return "—";
        }
        return "Day " + (best[0] + 1) + " · " + best[1];
    }

    /** Returns {0-based day, count} for the day with the most entries
     *  of the given category, earliest day on ties — or null when the
     *  log holds no entry of that category at all. */
    private static int[] bestDayByCategory(Sim sim, String category) {
        Map<Integer, Integer> perDay = new HashMap<Integer, Integer>();
        for (EventLog.Entry e : new ArrayList<EventLog.Entry>(sim.log.entries())) {
            if (!category.equals(e.category)) {
                continue;
            }
            int day = (int) (e.minute / Sim.DAY_MINUTES);
            Integer count = perDay.get(day);
            perDay.put(day, count == null ? 1 : count + 1);
        }
        if (perDay.isEmpty()) {
            return null;
        }
        int bestDay = -1;
        int bestCount = -1;
        for (Map.Entry<Integer, Integer> entry : perDay.entrySet()) {
            int day = entry.getKey();
            int count = entry.getValue();
            if (count > bestCount || (count == bestCount && day < bestDay)) {
                bestDay = day;
                bestCount = count;
            }
        }
        return new int[] { bestDay, bestCount };
    }
}

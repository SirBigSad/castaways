package com.castaway.sim;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.DailyRecord;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Castaway Codex v1.8.11 chunk J1 — Timeline replay + daily recaps
 * (design doc §5.7, mockup 07).
 *
 * <p>A HISTORY viewer, not a live transport bar: the live simulation
 * keeps running underneath at real-time 1×, and nothing here touches
 * it — no {@code Sim.advance}, no speed change, no pause. Playback
 * only advances the VIEWED day, by re-rendering this page for the
 * next day. Playback state is per-render only (static fields in this
 * class, never persisted, never saved).
 *
 * <p>Map rewind is NOT implemented: no discovered-by-day data exists,
 * so the map is not part of this screen.
 *
 * <p>Read-only: no sim state is mutated, no RNG is consumed. Recap
 * lines are verbatim log / archive lines from
 * {@link Sim#dayRecap(int)}; counts and deltas are data fragments.
 * The one composed sentence is the empty-state line for a day before
 * recording started. Times are 12-hour via {@link WikiUi#clock12};
 * temperatures are not shown here (no temperature data in a recap).
 *
 * <p>Page kind: {@code PAGE_REPLAY = 103} — the shell chunk adds it to
 * {@link CodexNav}; the literal is used here with this comment so
 * this file compiles before the shell lands.
 */
public final class CodexReplay {

    /** Page kind for the replay screen (shell chunk adds it to CodexNav). */
    public static final int PAGE_REPLAY = 103;

    /** Playback step delay at 1×: one viewed day per 2 seconds. */
    private static final long STEP_MS_1X = 2000;
    /** Playback step delay at 4×: one viewed day per 0.5 seconds. */
    private static final long STEP_MS_4X = 500;

    private CodexReplay() {}

    // ------------------------------------------------------- playback state
    // Per-render only: static fields, never persisted. The step runnable
    // only fires while the content view it was scheduled from is still
    // attached, so leaving the page drops playback instead of reopening it.

    private static final Handler PLAYBACK_HANDLER = new Handler(Looper.getMainLooper());
    private static boolean playbackPlaying = false;
    /** 1 or 4 — the replay speed the user picked. */
    private static int playbackSpeed = 1;
    private static CodexNav playbackNav;
    private static Sim playbackSim;
    private static LinearLayout playbackContent;
    private static int playbackDay = -1;

    private static final Runnable PLAYBACK_STEP = new Runnable() {
        @Override
        public void run() {
            if (!playbackPlaying || playbackNav == null || playbackSim == null
                    || playbackContent == null || playbackDay < 0) {
                return;
            }
            if (!playbackContent.isAttachedToWindow()) {
                // The user left the replay page; drop playback, do not reopen it.
                stopPlayback();
                return;
            }
            int currentDay = playbackSim.dayNumber();
            if (playbackDay >= currentDay) {
                // Reached the latest day: playback pauses itself.
                stopPlayback();
                return;
            }
            playbackNav.go(PAGE_REPLAY, playbackDay + 1);
        }
    };

    /** Stop playback and drop any pending step. */
    private static void stopPlayback() {
        playbackPlaying = false;
        PLAYBACK_HANDLER.removeCallbacks(PLAYBACK_STEP);
    }

    private static long stepDelayMs() {
        return playbackSpeed == 4 ? STEP_MS_4X : STEP_MS_1X;
    }

    // ---------------------------------------------------------------- render

    /**
     * Render the replay page for one day.
     *
     * @param day 0-based day to view (day 1 = 0); clamped to
     *            {@code [0, sim.dayNumber()]}.
     */
    public static void render(CodexNav nav, Sim sim, LinearLayout content, int day) {
        Context ctx = nav.context();
        int currentDay = sim.dayNumber();
        renderContent = content;
        if (day < 0) {
            day = 0;
        }
        if (day > currentDay) {
            day = currentDay;
        }
        final int viewedDay = day;

        // Remember this render for the playback step; a fresh render
        // replaces the context, so a stale view can never drive a step.
        playbackNav = nav;
        playbackSim = sim;
        playbackContent = content;
        playbackDay = viewedDay;
        if (playbackPlaying) {
            if (viewedDay >= currentDay) {
                stopPlayback();
            } else {
                PLAYBACK_HANDLER.removeCallbacks(PLAYBACK_STEP);
                PLAYBACK_HANDLER.postDelayed(PLAYBACK_STEP, stepDelayMs());
            }
        }

        Sim.DayRecap recap = sim.dayRecap(viewedDay);
        DailyRecord row = recap.islandRow;
        DailyRecord prevRow = viewedDay > 0 ? findRow(sim, viewedDay - 1) : null;

        addBanner(ctx, nav, viewedDay);
        content.addView(title(ctx, "Day " + (viewedDay + 1) + " recap"));
        addRecapCard(ctx, nav, sim, recap);
        if (row != null) {
            addKeyNumbers(ctx, row, prevRow);
        } else {
            TextView empty = bodyText(ctx,
                    "No record for this day yet \u2014 recording started with v1.8.11");
            empty.setTextColor(CodexTheme.TEXT_MUTED);
            content.addView(empty);
        }
        if (row != null && row.people != null && !row.people.isEmpty()) {
            addRoster(ctx, nav, sim, row, viewedDay);
        }
        addTimelineCard(ctx, nav, sim, viewedDay, currentDay);
        addChapterCard(ctx, sim, viewedDay, currentDay);
        content.addView(gap(ctx, CodexTheme.SPACE_16));
    }

    // ---------------------------------------------------------------- banner

    /** "Viewing Day N · Return to now" — the only place the viewed day is announced. */
    private static void addBanner(Context ctx, CodexNav nav, int viewedDay) {
        LinearLayout banner = horizontal(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(CodexTheme.ACCENT_EMBER_SOFT);
        bg.setCornerRadius(CodexTheme.dp(ctx, CodexTheme.RADIUS_CARD));
        banner.setBackground(bg);
        int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        banner.setPadding(padH, padV, padH, padV);
        banner.setGravity(Gravity.CENTER_VERTICAL);

        TextView viewing = bodyText(ctx, "Viewing Day " + (viewedDay + 1));
        CodexTheme.setFace(viewing, CodexTheme.heading(ctx));
        viewing.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        viewing.setTextColor(CodexTheme.ACCENT_EMBER);
        LinearLayout.LayoutParams viewingLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        viewing.setLayoutParams(viewingLp);
        banner.addView(viewing);

        View returnNow = nav.link("Return to now", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopPlayback();
                nav.goHome();
            }
        });
        banner.addView(returnNow);
        currentContent(banner);
    }

    // ------------------------------------------------------------- recap card

    /** The day's recap: verbatim top entries as log lines + a counts line. */
    private static void addRecapCard(Context ctx, CodexNav nav, Sim sim, Sim.DayRecap recap) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (EventLog.Entry e : recap.topEntries) {
            card.addView(recapLine(ctx, nav, sim, e));
        }
        TextView counts = bodyText(ctx, countsLine(recap));
        CodexTheme.setFace(counts, CodexTheme.data(ctx));
        counts.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        counts.setTextColor(CodexTheme.TEXT_SECONDARY);
        card.addView(counts);
        currentContent(card);
    }

    /**
     * One recap entry as a log line. Text is verbatim: archive entries
     * (category {@code ""}, personId -1) render as plain text with no
     * chip and no person link; a live entry whose text already starts
     * with the person's first name links that name in place, exactly
     * as the Log does, without changing the text.
     */
    private static LinearLayout recapLine(Context ctx, CodexNav nav, Sim sim, EventLog.Entry e) {
        String text = e.text == null ? "" : e.text;
        List<CodexWidgets.LogLink> links = null;
        if (e.personId >= 0 && e.category != null && !e.category.isEmpty()) {
            Person p = sim.getPerson(e.personId);
            if (p != null && p.firstName != null
                    && (text.startsWith(p.firstName + " ")
                    || text.startsWith(p.firstName + "\u2019s")
                    || text.startsWith(p.firstName + "'s")
                    || text.equals(p.firstName))) {
                final Person person = p;
                links = new ArrayList<>();
                links.add(new CodexWidgets.LogLink(p.firstName, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        nav.go(CodexNav.PAGE_PERSON, person.id);
                    }
                }));
            }
        }
        return CodexWidgets.logLine(ctx, timeChip(sim, e), text, typeColor(e.category), links);
    }

    /** "6:40 PM" — 12-hour time with AM/PM (v1.8.9 standing rule). */
    private static String timeChip(Sim sim, EventLog.Entry e) {
        return WikiUi.clock12(sim.hourOfMinute(e.minute), sim.minuteOfMinute(e.minute));
    }

    /** Counts line: non-zero counts, except the total which is always shown. */
    private static String countsLine(Sim.DayRecap recap) {
        List<String> parts = new ArrayList<>();
        if (recap.deaths > 0) {
            parts.add(recap.deaths + (recap.deaths == 1 ? " death" : " deaths"));
        }
        if (recap.births > 0) {
            parts.add(recap.births + (recap.births == 1 ? " birth" : " births"));
        }
        if (recap.discoveries > 0) {
            parts.add(recap.discoveries + (recap.discoveries == 1 ? " discovery" : " discoveries"));
        }
        parts.add(recap.totalEntries + (recap.totalEntries == 1 ? " entry" : " entries"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(" \u00b7 ");
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    /** Type-dot colour per doc 9.3 — same mapping as the Log. */
    private static int typeColor(String category) {
        if (category == null || category.isEmpty()) {
            return CodexTheme.TEXT_PRIMARY;
        }
        if (EventLog.BIRTH.equals(category) || EventLog.MILESTONE.equals(category)) {
            return CodexTheme.STAT_HEALTH;
        }
        if (EventLog.DEATH.equals(category) || EventLog.HEALTH.equals(category)
                || EventLog.FIRE.equals(category)) {
            return CodexTheme.STAT_DANGER;
        }
        if (EventLog.FOOD.equals(category) || EventLog.SHELTER.equals(category)
                || EventLog.CRAFT.equals(category)) {
            return CodexTheme.STAT_FOOD;
        }
        if (EventLog.WATER.equals(category) || EventLog.WEATHER.equals(category)
                || EventLog.DEPARTURE.equals(category)) {
            return CodexTheme.STAT_WATER;
        }
        if (EventLog.SOCIAL.equals(category) || EventLog.MIND.equals(category)
                || EventLog.THOUGHT.equals(category) || EventLog.DREAM.equals(category)
                || EventLog.MORAL.equals(category) || EventLog.DIALOGUE.equals(category)) {
            return CodexTheme.STAT_ENERGY;
        }
        if (EventLog.FACTION.equals(category)) {
            return CodexTheme.RESERVE_TEAL;
        }
        return CodexTheme.TEXT_PRIMARY;
    }

    // ------------------------------------------------------------ key numbers

    /** Day-end ALIVE / MORALE with deltas vs the previous day, plus WATER and FOOD. */
    private static void addKeyNumbers(Context ctx, DailyRecord row, DailyRecord prevRow) {
        LinearLayout pair = horizontal(ctx);
        pair.addView(keyCard(ctx, "ALIVE", String.valueOf(row.population),
                prevRow == null ? null : row.population - prevRow.population));
        pair.addView(keyCard(ctx, "MORALE", String.valueOf(Math.round(row.avgMorale)),
                prevRow == null ? null
                        : (int) Math.round(row.avgMorale) - (int) Math.round(prevRow.avgMorale)));
        currentContent(pair);

        LinearLayout stocks = horizontal(ctx);
        stocks.addView(CodexWidgets.statChip(ctx, "WATER", fmtNum(row.waterLitres) + " L",
                CodexTheme.STAT_WATER, (String) null));
        stocks.addView(CodexWidgets.statChip(ctx, "FOOD", fmtNum(row.foodMeals) + " meals",
                CodexTheme.STAT_FOOD, (String) null));
        currentContent(stocks);
    }

    /** One key-number card: label, big number, delta ("▼1" / "▲2" / "–"). */
    private static LinearLayout keyCard(Context ctx, String label, String value, Integer delta) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        int margin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        lp.setMargins(margin, 0, margin, 0);
        card.setLayoutParams(lp);

        TextView labelView = labelText(ctx, label);
        card.addView(labelView);

        LinearLayout numberRow = horizontal(ctx);
        numberRow.setGravity(Gravity.CENTER_VERTICAL);
        numberRow.addView(CodexWidgets.keyNumber(ctx, value, CodexTheme.TEXT_PRIMARY));
        if (delta != null) {
            TextView deltaView = bodyText(ctx, deltaText(delta));
            CodexTheme.setFace(deltaView, CodexTheme.data(ctx));
            deltaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
            deltaView.setTextColor(delta < 0 ? CodexTheme.STAT_DANGER
                    : delta > 0 ? CodexTheme.STAT_HEALTH : CodexTheme.TEXT_MUTED);
            LinearLayout.LayoutParams deltaLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            deltaLp.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            deltaView.setLayoutParams(deltaLp);
            numberRow.addView(deltaView);
        }
        card.addView(numberRow);
        return card;
    }

    private static String deltaText(int delta) {
        if (delta > 0) {
            return "\u25b2" + delta;
        }
        if (delta < 0) {
            return "\u25bc" + (-delta);
        }
        return "\u2013";
    }

    // ----------------------------------------------------------------- roster

    /** That day's people, from the day's DailyRecord: name + health % + status word. */
    private static void addRoster(Context ctx, CodexNav nav, Sim sim,
            DailyRecord row, int viewedDay) {
        currentContent(CodexWidgets.sectionHeader(ctx, "Survivors"));
        List<DailyRecord.PersonDay> people = new ArrayList<>(row.people);
        people.sort((a, b) -> {
            int ra = rosterRank(a);
            int rb = rosterRank(b);
            if (ra != rb) {
                return Integer.compare(ra, rb);
            }
            String na = firstName(sim, a.personId);
            String nb = firstName(sim, b.personId);
            return na.compareTo(nb);
        });
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (int i = 0; i < people.size(); i++) {
            DailyRecord.PersonDay pd = people.get(i);
            card.addView(rosterRow(ctx, nav, sim, pd, viewedDay));
            if (i < people.size() - 1) {
                card.addView(hairline(ctx));
            }
        }
        currentContent(card);
    }

    /** Sort rank: Critical 0, Watch 1, Good 2, deceased / departed 3 (doc 4.2 order). */
    private static int rosterRank(DailyRecord.PersonDay pd) {
        if (!pd.alive || pd.departed) {
            return 3;
        }
        return statusRank(statusForDay(pd));
    }

    private static int statusRank(CodexWidgets.Status s) {
        switch (s) {
            case CRITICAL:
                return 0;
            case WATCH:
                return 1;
            case GOOD:
                return 2;
            case INACTIVE:
            default:
                return 3;
        }
    }

    /**
     * §4.2 status from the day's vitals: worst of health / water /
     * food, Critical below 25, Watch below 60 (same 25/60 rule as the
     * roster's live status).
     */
    private static CodexWidgets.Status statusForDay(DailyRecord.PersonDay pd) {
        double worst = Math.min(pd.health, Math.min(pd.water, pd.food));
        if (worst < CodexTheme.STATUS_CRITICAL_AT) {
            return CodexWidgets.Status.CRITICAL;
        }
        if (worst < CodexTheme.STATUS_WATCH_AT) {
            return CodexWidgets.Status.WATCH;
        }
        return CodexWidgets.Status.GOOD;
    }

    private static LinearLayout rosterRow(Context ctx, CodexNav nav, Sim sim,
            DailyRecord.PersonDay pd, int viewedDay) {
        LinearLayout rowLayout = horizontal(ctx);
        rowLayout.setGravity(Gravity.CENTER_VERTICAL);
        rowLayout.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        final Person person = sim.getPerson(pd.personId);
        if (person != null) {
            rowLayout.setClickable(true);
            rowLayout.setFocusable(true);
            rowLayout.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    stopPlayback();
                    nav.go(CodexNav.PAGE_PERSON, person.id);
                }
            });
        }

        TextView name = bodyText(ctx, firstName(sim, pd.personId));
        CodexTheme.setFace(name, CodexTheme.heading(ctx));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        name.setTextColor(CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        name.setLayoutParams(nameLp);
        rowLayout.addView(name);

        TextView health = bodyText(ctx, Math.round(pd.health) + "%");
        CodexTheme.setFace(health, CodexTheme.data(ctx));
        health.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        health.setTextColor(CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams healthLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        healthLp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        health.setLayoutParams(healthLp);
        rowLayout.addView(health);

        if (!pd.alive) {
            int diedDay = person != null && person.deathMinute >= 0
                    ? (int) (person.deathMinute / Sim.DAY_MINUTES) + 1
                    : viewedDay + 1;
            rowLayout.addView(CodexWidgets.chip(ctx, "Died D" + diedDay));
        } else if (pd.departed) {
            int sailedDay = person != null && person.departedMinute >= 0
                    ? (int) (person.departedMinute / Sim.DAY_MINUTES) + 1
                    : viewedDay + 1;
            rowLayout.addView(CodexWidgets.chip(ctx, "Sailed D" + sailedDay));
        } else {
            rowLayout.addView(CodexWidgets.statusChip(ctx, statusForDay(pd)));
        }
        return rowLayout;
    }

    private static String firstName(Sim sim, int personId) {
        Person p = sim.getPerson(personId);
        return p != null && p.firstName != null ? p.firstName : "?";
    }

    // ------------------------------------------------------- timeline + playback

    /** Scrubber (one dot per day, D1 to the current day) + playback controls. */
    private static void addTimelineCard(Context ctx, CodexNav nav, Sim sim,
            int viewedDay, int currentDay) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(labelText(ctx, "TIMELINE"));

        Map<Integer, DailyRecord> rows = new HashMap<>();
        for (DailyRecord r : sim.dailyRecords) {
            rows.put(r.day, r);
        }
        LinearLayout dots = horizontal(ctx);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        for (int d = 0; d <= currentDay; d++) {
            dots.addView(dayCell(ctx, nav, sim, rows, d, viewedDay, currentDay));
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setLayoutParams(matchWrap());
        scroll.addView(dots);
        card.addView(scroll);

        LinearLayout controls = horizontal(ctx);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(0, CodexTheme.dp(ctx, CodexTheme.SPACE_8), 0, 0);
        final int atDay = viewedDay;
        if (playbackPlaying) {
            controls.addView(CodexWidgets.secondaryButton(ctx, "Pause",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            stopPlayback();
                            nav.go(PAGE_REPLAY, atDay);
                        }
                    }));
        } else {
            controls.addView(CodexWidgets.primaryButton(ctx, "Play",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (atDay >= sim.dayNumber()) {
                                return;
                            }
                            playbackPlaying = true;
                            nav.go(PAGE_REPLAY, atDay);
                        }
                    }));
        }
        controls.addView(speedButton(ctx, nav, sim, atDay, 1));
        controls.addView(speedButton(ctx, nav, sim, atDay, 4));
        card.addView(controls);

        card.addView(CodexWidgets.summaryLine(ctx, "Dots = big moments"));
        currentContent(card);
    }

    /** One day cell: tappable 44dp target, dot + D-label (first / viewed / last only). */
    private static LinearLayout dayCell(Context ctx, CodexNav nav, Sim sim,
            Map<Integer, DailyRecord> rows, int d, int viewedDay, int currentDay) {
        final int tappedDay = d;
        LinearLayout cell = vertical(ctx);
        cell.setGravity(Gravity.CENTER);
        cell.setMinimumWidth(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        cell.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopPlayback();
                nav.go(PAGE_REPLAY, tappedDay);
            }
        });

        int deaths;
        int discoveries;
        DailyRecord row = rows.get(d);
        if (row != null) {
            deaths = row.deaths;
            discoveries = row.discoveries;
        } else {
            Sim.DayRecap recap = sim.dayRecap(d);
            deaths = recap.deaths;
            discoveries = recap.discoveries;
        }
        int dotColor = deaths >= 1 ? CodexTheme.STATUS_CRITICAL
                : discoveries >= 1 ? CodexTheme.ACCENT_EMBER : CodexTheme.TEXT_MUTED;

        View dot = new View(ctx);
        GradientDrawable dotDrawable = new GradientDrawable();
        dotDrawable.setShape(GradientDrawable.OVAL);
        dotDrawable.setColor(dotColor);
        boolean isViewed = d == viewedDay;
        int dotSize = CodexTheme.dp(ctx, isViewed ? CodexTheme.SPACE_16 : CodexTheme.SPACE_8);
        if (isViewed) {
            dotDrawable.setStroke(CodexTheme.dp(ctx, CodexTheme.STROKE_2),
                    CodexTheme.ACCENT_EMBER);
        }
        dot.setBackground(dotDrawable);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotLp.gravity = Gravity.CENTER;
        dot.setLayoutParams(dotLp);
        cell.addView(dot);

        String label = "";
        if (d == 0) {
            label = "D1";
        } else if (isViewed) {
            label = "D" + (d + 1);
        } else if (d == currentDay) {
            label = "D" + (d + 1);
        }
        TextView labelView = bodyText(ctx, label);
        CodexTheme.setFace(labelView, CodexTheme.data(ctx));
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        labelView.setTextColor(isViewed ? CodexTheme.TEXT_PRIMARY : CodexTheme.TEXT_MUTED);
        labelView.setGravity(Gravity.CENTER);
        cell.addView(labelView);
        return cell;
    }

    /** 1× / 4× speed chip: ember when selected, secondary when not. */
    private static View speedButton(Context ctx, CodexNav nav, Sim sim,
            int atDay, final int speed) {
        View.OnClickListener onClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playbackSpeed = speed;
                nav.go(PAGE_REPLAY, atDay);
            }
        };
        View button = playbackSpeed == speed
                ? CodexWidgets.primaryButton(ctx, speed + "\u00d7", onClick)
                : CodexWidgets.secondaryButton(ctx, speed + "\u00d7", onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        button.setLayoutParams(lp);
        return button;
    }

    // ---------------------------------------------------------------- chapter

    /** The chapter this day belongs to (days 1–7, 8–14, …): summed counts + population trend. */
    private static void addChapterCard(Context ctx, Sim sim, int viewedDay, int currentDay) {
        int start = (viewedDay / 7) * 7;
        int end = Math.min(start + 6, currentDay);
        int deaths = 0;
        int births = 0;
        int discoveries = 0;
        int total = 0;
        List<Float> population = new ArrayList<>();
        for (int d = start; d <= end; d++) {
            Sim.DayRecap recap = sim.dayRecap(d);
            deaths += recap.deaths;
            births += recap.births;
            discoveries += recap.discoveries;
            total += recap.totalEntries;
            if (recap.islandRow != null) {
                population.add((float) recap.islandRow.population);
            }
        }
        Sim.DayRecap chapter = new Sim.DayRecap(start,
                new ArrayList<EventLog.Entry>(), deaths, births, discoveries, total, null, false);

        LinearLayout card = CodexWidgets.entryCard(ctx);
        TextView heading = bodyText(ctx, "Days " + (start + 1) + "\u2013" + (end + 1));
        CodexTheme.setFace(heading, CodexTheme.heading(ctx));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        heading.setTextColor(CodexTheme.TEXT_PRIMARY);
        card.addView(heading);
        TextView counts = bodyText(ctx, countsLine(chapter));
        CodexTheme.setFace(counts, CodexTheme.data(ctx));
        counts.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        counts.setTextColor(CodexTheme.TEXT_SECONDARY);
        card.addView(counts);
        if (population.size() >= 2) {
            float[] values = new float[population.size()];
            for (int i = 0; i < population.size(); i++) {
                values[i] = population.get(i);
            }
            card.addView(CodexWidgets.trendChart(ctx, values, CodexTheme.STAT_HEALTH));
        }
        currentContent(card);
    }

    // ------------------------------------------------------------------ helpers

    private static DailyRecord findRow(Sim sim, int day) {
        for (DailyRecord r : sim.dailyRecords) {
            if (r.day == day) {
                return r;
            }
        }
        return null;
    }

    /** Whole numbers without a decimal point, otherwise one decimal. */
    private static String fmtNum(double value) {
        if (value == Math.round(value)) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    // -- minimal view builders (theme tokens only; CodexWidgets' own
    //    vertical()/matchWrap() helpers are private to that class).
    //    renderContent is set by render() so section builders stay short.

    private static LinearLayout renderContent;

    private static void currentContent(View view) {
        renderContent.addView(view);
    }

    private static LinearLayout vertical(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutParams(matchWrap());
        return layout;
    }

    private static LinearLayout horizontal(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setLayoutParams(matchWrap());
        return layout;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setText(text);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static TextView labelText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        tv.setTextColor(CodexTheme.TEXT_MUTED);
        tv.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        tv.setText(text);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static TextView title(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        CodexTheme.setFace(tv, CodexTheme.title(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setText(text);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static View gap(Context ctx, int dp) {
        View view = new View(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, CodexTheme.dp(ctx, dp));
        view.setLayoutParams(lp);
        return view;
    }

    // Hairline height (a 1dp divider — named so the no-raw-literals
    // scan stays green; the colour is the LINE_HAIRLINE token).
    private static final int HAIRLINE_HEIGHT_DP = 1;

    private static View hairline(Context ctx) {
        View view = new View(ctx);
        view.setBackgroundColor(CodexTheme.LINE_HAIRLINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, CodexTheme.dp(ctx, HAIRLINE_HEIGHT_DP));
        view.setLayoutParams(lp);
        return view;
    }
}

package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Aliveness;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.LogArchive;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Log tab (CODEX-DESIGN.md 5.4): the journal timeline, restyled.
 *
 * <p>What shows is exactly what {@code MainActivity.renderLog} /
 * {@code addLogRows} shows (inventory rows 279-283): the full log,
 * newest first, cap 300, the "Showing the newest N of M entries." cap
 * note, event illustrations (row 57), thought / dream / moral lines in
 * their distinct first-person forms, the attributed person's name as a
 * link, and the sleep-coherence guard
 * ({@link Aliveness#isWakingEntryVisible} — a waking line written inside
 * the person's current sleep stint never reaches the screen). Only the
 * look changes: day headers, a time chip + Fraunces-italic journal text
 * + type dot per entry ({@link CodexWidgets#logLine}), and the filter
 * chips and followed-survivor ember dots (inventory C-9).
 *
 * <p>Presentation comes from {@link CodexWidgets} + {@link CodexTheme}
 * only. Two formatting details are reproduced locally because the given
 * compile classpath has no {@code WikiUi}: the enum-name prettifying
 * ({@code FIRE_MAKING} to "Fire making") mirrors
 * {@code WikiUi.pretty}. The time chip ("6:40 PM", 12-hour with AM/PM,
 * v1.8.9) routes through {@link WikiUi#clock12} — the app's single
 * clock formatter. No sim state is read beyond the log and the
 * people it names; no RNG is consumed; nothing is mutated.
 *
 * <p>Day headers: true sticky headers need a different container than
 * the app's ScrollView, so day headers are
 * {@link CodexWidgets#sectionHeader} rows at the top of each day's
 * group (see the report — the host change is the shell chunk's file,
 * not this one).
 *
 * <p>Daily recap cards (doc 5.7) head each day section: the day's top
 * entries from {@link Sim#dayRecap(int)} (at most
 * {@link Sim#MAX_RECAP_ENTRIES}, verbatim) plus one counts line. A
 * chapter card closes each 7-day week (days 1–7, 8–14, …) once the
 * week has fully passed: the week's top 3 entries across its seven
 * day recaps, by the same severity ranking, plus summed counts. The
 * Archive section at the end of the log lists archived days whose
 * full text is gone from the live log (inventory row 283 / C-10):
 * "Day N", counts fragments, and the day's headlines verbatim, as
 * plain text — tapping a row does nothing. Recap, chapter, and
 * archive cards are day structure, not entries, so the five filters
 * never hide them. All recap / chapter / archive text is verbatim
 * log lines plus counts fragments and "Day N" / "Days A–B" labels —
 * no new prose is composed, so the uniqueness rule holds by
 * construction. An archived day's headline entries carry category
 * {@code ""} and personId -1; they render as plain text (no dot, no
 * time chip, no person link).
 *
 * <h2>Filter rules (derived from the real {@link EventLog} categories)</h2>
 * <ul>
 *   <li>All — every visible entry.</li>
 *   <li>Danger — {@code health} (injury / sickness), {@code fire},
 *       {@code weather} (storms). Deaths are not repeated here; the
 *       Deaths filter owns them.</li>
 *   <li>Discoveries — {@code discovery} only. No other category is a
 *       discovery; {@code skill} / {@code craft} are things learned or
 *       made, not places or things found, so they stay out.</li>
 *   <li>Relationships — {@code social}, {@code dialogue},
 *       {@code faction}. {@code moral} is excluded: it is an inner
 *       deliberation, not an interaction with another person.</li>
 *   <li>Deaths — {@code death} only. {@code departure} is excluded: a
 *       departure is someone sailing away with fate unknown, not a
 *       death.</li>
 * </ul>
 *
 * <h2>Type-dot colours (doc 9.3 — closest existing meaning)</h2>
 * <table>
 *   <tr><td>birth, milestone</td><td>stat.health (life)</td></tr>
 *   <tr><td>death, health, fire</td><td>stat.danger (harm / threat / sickness)</td></tr>
 *   <tr><td>food, shelter, craft</td><td>stat.food (food / supplies / resources)</td></tr>
 *   <tr><td>water, weather, departure</td><td>stat.water (liquids / weather / sea)</td></tr>
 *   <tr><td>social, mind, thought, dream, moral, dialogue</td><td>stat.energy (rest / mood / social)</td></tr>
 *   <tr><td>faction</td><td>reserve teal (a category, doc 9.3 reserve palette,
 *       always paired with the category label in the time chip)</td></tr>
 *   <tr><td>discovery, moment, skill, daily, anything else</td><td>text.primary (no meaning fits, doc 9.3)</td></tr>
 * </table>
 * The category name is also printed in the time chip
 * ("2:30 PM · health"), so the dot colour is never the only signal
 * (doc 10). A followed survivor's entry replaces the type dot with an
 * ember dot — {@link CodexWidgets#logLine} carries a single dot, so the
 * ember dot takes its place and the category stays readable in the chip.
 */
public final class CodexLog {

    private CodexLog() {}

    /** Filter labels (doc 5.4). */
    public static final String FILTER_ALL = "All";
    public static final String FILTER_DANGER = "Danger";
    public static final String FILTER_DISCOVERIES = "Discoveries";
    public static final String FILTER_RELATIONSHIPS = "Relationships";
    public static final String FILTER_DEATHS = "Deaths";

    private static final String[] FILTERS = {
        FILTER_ALL, FILTER_DANGER, FILTER_DISCOVERIES, FILTER_RELATIONSHIPS, FILTER_DEATHS
    };

    /** Newest-first cap, matching {@code renderLog} (inventory row 280). */
    private static final int CAP = 300;

    /** Filter state. UI state only — never sim state. It lives in this
     *  static field so it survives the app's 10 s re-render. */
    private static String filter = FILTER_ALL;

    /** Chip handler entry point: set the filter, then re-render. */
    public static void setFilter(String newFilter) {
        if (newFilter == null) {
            filter = FILTER_ALL;
            return;
        }
        for (String f : FILTERS) {
            if (f.equals(newFilter)) {
                filter = newFilter;
                return;
            }
        }
        filter = FILTER_ALL;
    }

    public static void render(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        // Mockup: serif "Log" title, no subtitle up top — the count
        // line moves to the bottom with the cap note.
        TextView title = new TextView(ctx);
        title.setText("Log");
        CodexTheme.setFace(title, CodexTheme.title(ctx));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(title);

        content.addView(filterRow(nav));

        // Snapshot: the live list can shrink mid-render (compactOld's
        // clear()+addAll, once a day; the load path's clear()+add) — the
        // same precedent as Maturity.java:660. (The harness crash here
        // was actually the loop below incrementing i++ past the end
        // instead of i--; the snapshot stays as cheap insurance.)
        List<EventLog.Entry> entries = new java.util.ArrayList<>(sim.log.entries());
        // Days whose full text the live log still holds — the Archive
        // section below lists only archived days outside this set.
        Set<Integer> liveDays = new HashSet<>();
        for (EventLog.Entry e : entries) {
            liveDays.add((int) (e.minute / Sim.DAY_MINUTES));
        }
        int shown = 0;
        int currentDay = -1;
        int i = entries.size() - 1;
        for (; i >= 0 && shown < CAP; i--, shown++) {
            EventLog.Entry e = entries.get(i);
            if (!Aliveness.isWakingEntryVisible(sim, e)) {
                continue;
            }
            if (!passesFilter(e.category)) {
                continue;
            }
            int day = (int) (e.minute / Sim.DAY_MINUTES);
            if (day != currentDay) {
                // The previous day's section is finished: a week-start
                // day closes its 7-day chapter (see addChapterCard).
                if (currentDay >= 0) {
                    addChapterCard(nav, sim, content, currentDay);
                }
                currentDay = day;
                content.addView(CodexWidgets.sectionHeader(ctx, "Day " + (day + 1)));
                addRecapCard(nav, sim, content, day);
            }
            Bitmap thumb = null;
            try {
                thumb = nav.eventImage(e);
            } catch (Exception ignored) {
                // A missing picture is simply skipped (row 57).
            }
            content.addView(entryRow(nav, sim, e));
            // v1.8.10: the illustration belongs to THIS entry, so it
            // renders BELOW its own text, never above it (see
            // CodexSurvivor.addLogRows — the same misread).
            if (thumb != null) {
                ImageView iv = CodexWidgets.portrait(ctx, thumb,
                        CodexWidgets.PortraitState.NORMAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        CodexTheme.dp(ctx, CodexTheme.SPACE_32 * 4 + CodexTheme.SPACE_12));
                lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
                iv.setLayoutParams(lp);
                content.addView(iv);
            }
        }
        // The last day's section ends with the list — but only if the
        // loop ran to the oldest entry. A CAP cut-off mid-day leaves
        // that day unfinished, so its chapter waits for a fuller view.
        if (currentDay >= 0 && i < 0) {
            addChapterCard(nav, sim, content, currentDay);
        }
        if (shown == 0) {
            content.addView(bodyText(ctx, FILTER_ALL.equals(filter)
                    ? "No entries in the log yet."
                    : "Nothing in the log matches that filter yet."));
        } else if (entries.size() > CAP) {
            content.addView(smallText(ctx,
                    "Showing the newest " + CAP + " of " + entries.size() + " entries."));
        }
        content.addView(smallText(ctx, "The log holds " + entries.size()
                + " entries — oldest first in the record, newest first here."));

        addArchiveSection(nav, sim, content, liveDays);

        // Categories footer (inventory row 281): chips open the Search
        // tab with the term prefilled, as the old footer did.
        content.addView(CodexWidgets.sectionHeader(ctx, "Categories"));
        LinearLayout catRow = new LinearLayout(ctx);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        for (final String cat : new String[]{"Raft", "Book", "Beach"}) {
            catRow.addView(CodexWidgets.chip(ctx, cat, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.searchFor(cat);
                }
            }));
        }
        content.addView(catRow);

        CodexEntity.allData(nav, content, "All data", sim.log);
    }

    // ------------------------------------------------------------ filter chips

    private static HorizontalScrollView filterRow(final CodexNav nav) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (final String f : FILTERS) {
            TextView chip = CodexWidgets.chip(ctx, f, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setFilter(f);
                    nav.refresh();
                }
            });
            if (f.equals(filter)) {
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

    /** Exact rule per filter; see the class javadoc. */
    private static boolean passesFilter(String category) {
        if (FILTER_ALL.equals(filter)) {
            return true;
        }
        if (FILTER_DANGER.equals(filter)) {
            return EventLog.HEALTH.equals(category)
                    || EventLog.FIRE.equals(category)
                    || EventLog.WEATHER.equals(category);
        }
        if (FILTER_DISCOVERIES.equals(filter)) {
            return EventLog.DISCOVERY.equals(category);
        }
        if (FILTER_RELATIONSHIPS.equals(filter)) {
            return EventLog.SOCIAL.equals(category)
                    || EventLog.DIALOGUE.equals(category)
                    || EventLog.FACTION.equals(category);
        }
        if (FILTER_DEATHS.equals(filter)) {
            return EventLog.DEATH.equals(category);
        }
        return true;
    }

    // -------------------------------------------------------------- one entry

    private static LinearLayout entryRow(CodexNav nav, Sim sim, EventLog.Entry e) {
        Context ctx = nav.context();
        Person p = e.personId >= 0 ? sim.getPerson(e.personId) : null;

        String journalText = e.text == null ? "" : e.text;
        List<CodexWidgets.LogLink> links = null;
        if (p != null) {
            final Person person = p;
            String first = p.firstName;
            if (EventLog.THOUGHT.equals(e.category)) {
                journalText = first + " thinks: \u201c" + journalText + "\u201d";
            } else if (EventLog.DREAM.equals(e.category)) {
                journalText = first + " dreams: \u201c" + journalText + "\u201d";
            } else if (startsWithName(journalText, first)) {
                // Text already starts with the person's name (v1.8.2 guard
                // in WikiUi.linkedNameLine / italicLine): link it in place
                // instead of doubling it.
            } else if (EventLog.MORAL.equals(e.category)) {
                journalText = first + " — " + journalText;
            } else {
                journalText = first + " — " + journalText;
            }
            links = new ArrayList<>();
            links.add(new CodexWidgets.LogLink(first, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nav.go(CodexNav.PAGE_PERSON, person.id);
                }
            }));
        }

        int dotColor = typeColor(e.category);
        if (p != null && nav.isWatched("person:" + p.id)) {
            // Followed survivor (doc 5.4): the entry's dot is ember.
            // The category stays readable in the time chip.
            dotColor = CodexTheme.ACCENT_EMBER;
        }
        return CodexWidgets.logLine(ctx, timeChip(sim, e), journalText, dotColor, links);
    }

    private static boolean startsWithName(String text, String firstName) {
        return text.startsWith(firstName + " ")
                || text.startsWith(firstName + "'s")
                || text.equals(firstName);
    }

    /** "6:40 PM" — 12-hour time with AM/PM (v1.8.9). The day is the section
     *  header above the group; the type dot carries the category. */
    private static String timeChip(Sim sim, EventLog.Entry e) {
        return formatTime(sim, e.minute);
    }

    /** "6:40 PM" from a sim minute — 12-hour with AM/PM (v1.8.9). */
    private static String formatTime(Sim sim, long minute) {
        int hour = sim.hourOfMinute(minute);
        int min = sim.minuteOfMinute(minute);
        return WikiUi.clock12(hour, min);
    }

    /** Type-dot colour per doc 9.3; see the class javadoc table. */
    private static int typeColor(String category) {
        if (category == null) {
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

    // ------------------------------------------------------- recap + chapter
    // Daily recap cards (doc 5.7) head each day section; chapter cards
    // close each 7-day week; the Archive section lists archived days
    // whose full text is gone from the live log (inventory C-10).
    // Recap/chapter/archive cards are day structure, not entries: the
    // filters never hide them. All text is verbatim log lines plus
    // counts fragments and "Day N" / "Days A–B" labels — no new prose.

    /** Recap card heading one day's section: the day's top entries
     *  (verbatim, as small log lines) + one counts line. A day with no
     *  entries at all gets no card, not an empty one. */
    private static void addRecapCard(CodexNav nav, Sim sim, LinearLayout content, int day) {
        Sim.DayRecap recap = sim.dayRecap(day);
        if (recap.totalEntries <= 0) {
            return;
        }
        Context ctx = nav.context();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.sectionHeader(ctx, "Recap"));
        for (EventLog.Entry e : recap.topEntries) {
            card.addView(recapLine(nav, sim, e));
        }
        card.addView(smallText(ctx, countsText(recap.deaths, recap.births,
                recap.discoveries, recap.totalEntries)));
        content.addView(card);
    }

    /**
     * Chapter card closing a 7-day week. Only a week-start day (days 1,
     * 8, 15, … — 0-based 0, 7, 14, …) closes a chapter, and only once
     * the whole week has passed ({@code sim.dayNumber()} past the
     * week's last day). In the newest-first list the chapter renders
     * after the week's oldest day's entries — i.e. after the 7th day
     * group encountered while reading down the list — and before the
     * next older day's header. A week with no entries at all gets no
     * card. The week's top 3 entries are picked from the seven day
     * recaps' top entries (at most 4 each) by the same severity
     * ranking the engine uses inside a day (see {@link #recapScore}),
     * then read in chronological order.
     */
    private static void addChapterCard(CodexNav nav, Sim sim, LinearLayout content, int day) {
        if (day % 7 != 0 || sim.dayNumber() < day + 7) {
            return;
        }
        int deaths = 0, births = 0, discoveries = 0, total = 0;
        List<EventLog.Entry> candidates = new ArrayList<>();
        for (int d = day; d <= day + 6; d++) {
            Sim.DayRecap recap = sim.dayRecap(d);
            deaths += recap.deaths;
            births += recap.births;
            discoveries += recap.discoveries;
            total += recap.totalEntries;
            candidates.addAll(recap.topEntries);
        }
        if (total <= 0) {
            return;
        }
        candidates.sort((a, b) -> {
            int sa = recapScore(a);
            int sb = recapScore(b);
            if (sa != sb) return Integer.compare(sb, sa);
            return Long.compare(b.minute, a.minute);
        });
        List<EventLog.Entry> top = new ArrayList<>();
        for (int k = 0; k < Math.min(3, candidates.size()); k++) {
            top.add(candidates.get(k));
        }
        top.sort((a, b) -> Long.compare(a.minute, b.minute));
        Context ctx = nav.context();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(cardTitle(ctx, "Days " + (day + 1) + "\u2013" + (day + 7)));
        for (EventLog.Entry e : top) {
            card.addView(recapLine(nav, sim, e));
        }
        card.addView(smallText(ctx, countsText(deaths, births, discoveries, total)));
        content.addView(card);
    }

    /**
     * Severity rank for a chapter candidate — mirrors
     * {@code Sim.recapScore} (private) plus {@code Sim.seriousHealth}
     * (private): the engine's ranking is death, birth, departure,
     * discovery, milestone, faction first, then serious-health lines,
     * then entries about a named person; archive headlines score low
     * so a permanent-record entry always outranks one. Keep in step
     * with Sim.java if the engine ranking changes. {@code dayRecap}
     * already applies this ranking inside each day; this copy exists
     * only to rank ACROSS days for a chapter card.
     */
    private static int recapScore(EventLog.Entry e) {
        int score;
        String category = e.category == null ? "" : e.category;
        switch (category) {
            case EventLog.DEATH: score = 100; break;
            case EventLog.BIRTH: score = 90; break;
            case EventLog.DEPARTURE: score = 85; break;
            case EventLog.DISCOVERY: score = 80; break;
            case EventLog.MILESTONE: score = 70; break;
            case EventLog.FACTION: score = 60; break;
            case EventLog.FIRE: score = 20; break;
            case "": score = 10; break;
            default: score = 0; break;
        }
        if (seriousHealth(e.text)) score += 30;
        if (e.personId >= 0) score += 5;
        return score;
    }

    /** Mirrors {@code Sim.seriousHealth} (private) — same keyword list. */
    private static boolean seriousHealth(String text) {
        if (text == null) return false;
        String low = text.toLowerCase(java.util.Locale.US);
        return low.contains("infection") || low.contains("broken") || low.contains("fracture")
                || low.contains("fever") || low.contains("collapsed") || low.contains("bitten")
                || low.contains("burn") || low.contains("died") || low.contains("poisoning")
                || low.contains("asthma") || low.contains("toothache") || low.contains("wound");
    }

    /** "1 death · 2 discoveries · 42 entries" — zero counts omitted
     *  except the total, which always shows. */
    private static String countsText(int deaths, int births, int discoveries, int total) {
        StringBuilder sb = new StringBuilder();
        if (deaths > 0) {
            sb.append(deaths).append(deaths == 1 ? " death" : " deaths");
        }
        if (births > 0) {
            if (sb.length() > 0) sb.append(" \u00b7 ");
            sb.append(births).append(births == 1 ? " birth" : " births");
        }
        if (discoveries > 0) {
            if (sb.length() > 0) sb.append(" \u00b7 ");
            sb.append(discoveries).append(discoveries == 1 ? " discovery" : " discoveries");
        }
        if (sb.length() > 0) sb.append(" \u00b7 ");
        sb.append(total).append(total == 1 ? " entry" : " entries");
        return sb.toString();
    }

    /**
     * One recap/chapter line: a small log line (dot + time chip +
     * journal text, smaller than a timeline entry) with the person's
     * name linked in place when it occurs in the verbatim text — the
     * text itself is never prefixed or rewritten. An archive headline
     * (category "" — text kept, category and person lost) renders as
     * plain text: no dot, no time chip, no link. A followed survivor's
     * entry keeps its ember dot here, as in {@link #entryRow}.
     */
    private static View recapLine(CodexNav nav, Sim sim, EventLog.Entry e) {
        Context ctx = nav.context();
        if ("".equals(e.category)) {
            return plainLine(ctx, e.text);
        }
        String text = e.text == null ? "" : e.text;
        Person p = e.personId >= 0 ? sim.getPerson(e.personId) : null;
        List<CodexWidgets.LogLink> links = null;
        if (p != null && text.contains(p.firstName)) {
            final Person person = p;
            links = new ArrayList<>();
            links.add(new CodexWidgets.LogLink(p.firstName, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.go(CodexNav.PAGE_PERSON, person.id);
                }
            }));
        }
        int dotColor = typeColor(e.category);
        if (p != null && nav.isWatched("person:" + p.id)) {
            dotColor = CodexTheme.ACCENT_EMBER;
        }
        return smallLogLine(ctx, formatTime(sim, e.minute), text, dotColor, links);
    }

    /** Small log line: the {@link CodexWidgets#logLine} layout (dot +
     *  time chip above journal text) with chip-size text, for
     *  recap/chapter cards. Colours, spacing, and fonts all come from
     *  {@link CodexTheme}; no raw literals. */
    private static LinearLayout smallLogLine(Context ctx, String timeChip, String journalText,
            int dotColor, List<CodexWidgets.LogLink> links) {
        LinearLayout column = new LinearLayout(ctx);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        int gap = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        column.setPadding(0, gap, 0, gap);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        View dot = new View(ctx);
        GradientDrawable dotDrawable = new GradientDrawable();
        dotDrawable.setShape(GradientDrawable.OVAL);
        dotDrawable.setColor(dotColor);
        dot.setBackground(dotDrawable);
        int dotSize = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotParams.rightMargin = gap;
        dotParams.gravity = Gravity.CENTER_VERTICAL;
        dot.setLayoutParams(dotParams);
        top.addView(dot);

        top.addView(CodexWidgets.chip(ctx, timeChip));
        column.addView(top);

        TextView text = new TextView(ctx);
        text.setText(journalText);
        CodexTheme.setFace(text, CodexTheme.journal(ctx));
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        text.setTextColor(CodexTheme.TEXT_PRIMARY);
        text.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        if (links != null && !links.isEmpty() && journalText != null) {
            SpannableString spannable = new SpannableString(journalText);
            for (CodexWidgets.LogLink link : links) {
                int start = journalText.indexOf(link.anchor);
                if (start < 0 || link.onClick == null) {
                    continue;
                }
                final View.OnClickListener onClick = link.onClick;
                spannable.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        onClick.onClick(widget);
                    }

                    @Override
                    public void updateDrawState(TextPaint ds) {
                        ds.setColor(CodexTheme.ACCENT_EMBER);
                        ds.setUnderlineText(true);
                    }
                }, start, start + link.anchor.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            text.setText(spannable);
            text.setMovementMethod(LinkMovementMethod.getInstance());
        }
        text.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        text.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        text.setLayoutParams(textParams);
        column.addView(text);
        return column;
    }

    /** Plain-text line for an archive headline: journal text only —
     *  no dot, no time chip, no link. */
    private static TextView plainLine(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text == null ? "" : text);
        CodexTheme.setFace(tv, CodexTheme.journal(ctx));
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        tv.setLayoutParams(lp);
        return tv;
    }

    /** Card title ("Day N", "Days A–B"): heading face, primary text. */
    private static TextView cardTitle(Context ctx, String text) {
        TextView title = new TextView(ctx);
        title.setText(text);
        CodexTheme.setFace(title, CodexTheme.heading(ctx));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        title.setLayoutParams(lp);
        return title;
    }

    // ------------------------------------------------------------ the archive

    /**
     * Archive section (inventory C-10): one card per archived day whose
     * full text is no longer in the live log, newest first. Each card
     * is plain text — no links, no tap action: "Day N", the counts
     * fragments (deaths / births / discoveries / total), and the day's
     * headlines verbatim. Days that still have live entries are
     * skipped: their timeline section (plus recap card) already shows
     * them in full. No section at all when there is nothing to list.
     */
    private static void addArchiveSection(CodexNav nav, Sim sim, LinearLayout content,
            Set<Integer> liveDays) {
        Context ctx = nav.context();
        List<LogArchive.DaySummary> archived = new ArrayList<>(sim.log.archive.days());
        boolean headed = false;
        for (int a = archived.size() - 1; a >= 0; a--) {
            LogArchive.DaySummary d = archived.get(a);
            if (liveDays.contains(d.day)) {
                continue;
            }
            if (!headed) {
                content.addView(CodexWidgets.sectionHeader(ctx, "Archive"));
                headed = true;
            }
            LinearLayout card = CodexWidgets.entryCard(ctx);
            card.addView(cardTitle(ctx, "Day " + (d.day + 1)));
            card.addView(smallText(ctx, countsText(
                    archiveCount(d, EventLog.DEATH),
                    archiveCount(d, EventLog.BIRTH),
                    archiveCount(d, EventLog.DISCOVERY),
                    d.total)));
            for (String headline : d.headlines) {
                card.addView(plainLine(ctx, headline));
            }
            content.addView(card);
        }
    }

    /** One category's archived count for a day, 0 when absent. */
    private static int archiveCount(LogArchive.DaySummary d, String category) {
        Integer n = d.counts.get(category);
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------ local text
    // CodexWidgets has no plain body/small builders, so these two use
    // CodexTheme tokens directly — no raw hex, font, or spacing value.

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static TextView smallText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        tv.setLayoutParams(lp);
        return tv;
    }
}

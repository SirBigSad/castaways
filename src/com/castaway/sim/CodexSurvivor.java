package com.castaway.sim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Aliveness;
import com.castaway.sim.engine.Body;
import com.castaway.sim.engine.BodyCondition;
import com.castaway.sim.engine.BodyPart;
import com.castaway.sim.engine.Civilization;
import com.castaway.sim.engine.Clothing;
import com.castaway.sim.engine.Conflict;
import com.castaway.sim.engine.DailyRecord;
import com.castaway.sim.engine.Decomposition;
import com.castaway.sim.engine.Dialogue;
import com.castaway.sim.engine.Disease;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Genetics;
import com.castaway.sim.engine.Memory;
import com.castaway.sim.engine.Pain;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Personality;
import com.castaway.sim.engine.Planning;
import com.castaway.sim.engine.Relationship;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Structure;
import com.castaway.sim.engine.Thought;
import com.castaway.sim.engine.Tool;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.Units;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Castaway Codex survivor entry (CODEX-DESIGN.md 5.3).
 *
 * <p>Restyles {@code MainActivity.renderPerson} / {@code renderMemorial}
 * (inventory rows 110-161) in Codex tokens. The old methods are the spec
 * for WHAT the page shows; this file only decides HOW it looks. Nothing
 * renderPerson shows is dropped: every section below appears in the same
 * relative order, and anything unmappable lands in "All data"
 * (doc 8.5 tier 3). Read-only Sim access, no RNG consumed, no state
 * mutated. Presentation comes only from {@link CodexWidgets} and
 * {@link CodexTheme}; the only {@link WikiUi} calls are its data
 * formatters (pretty / signed / affinityWord / fmtSimMinute /
 * fmtIslandTime / fmtDateTime), never its styling.
 *
 * <p>Plain Java + framework Views only, minSdk 26.
 */
public final class CodexSurvivor {

    private CodexSurvivor() {}

    // Caps copied from the old page (addLogRows / thoughts / dreams /
    // reflections / moments / dialogue counts in MainActivity).
    private static final int LOG_CAP = 50;
    private static final int THOUGHTS_CAP = 8;
    private static final int DREAMS_CAP = 6;
    private static final int REFLECTIONS_CAP = 6;
    private static final int MOMENTS_CAP = 3;
    private static final int DIALOGUES_CAP = 3;
    private static final int TEETH_SHOWN = 10;
    private static final int TEETH_TOTAL = 32;

    /** SharedPreferences file MainActivity.uiPrefs() uses. */
    private static final String UI_PREFS_NAME = "castaway-ui";
    /** Pin store: a string set in the same prefs file (see render actions). */
    private static final String PINNED_KEYS = "pinned_keys";

    // ------------------------------------------------------------- entry point

    /**
     * Renders one survivor's entry into {@code content}, in doc 5.3
     * order: breadcrumb + header, jump chips, key number + summary
     * line, vitals row, infobox, traits, then the old page's
     * sections in their old order, then actions, then "All data".
     * Swipe left/right moves to the next/previous survivor in
     * sim.people order. Deceased / departed survivors get the
     * memorial body instead of the live sections (inventory rows
     * 156-161).
     */
    public static void render(CodexNav nav, Sim sim, LinearLayout content, int personId) {
        Context ctx = nav.context();
        Person p = sim.getPerson(personId);
        if (p == null) {
            TextView title = new TextView(ctx);
            title.setText("No such person");
            CodexTheme.setFace(title, CodexTheme.title(ctx));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
            title.setTextColor(CodexTheme.TEXT_PRIMARY);
            content.addView(title);
            content.addView(bodyText(ctx, "That page no longer exists."));
            return;
        }

        addSwipeNavigation(nav, sim, content, p);
        addHeader(nav, sim, content, p);
        addJumpChips(nav, content, p);
        if (!p.alive) {
            addMemorialBody(nav, sim, content, p);
            addCategoriesFooter(nav, content, p);
            addActions(nav, content, p);
            CodexEntity.allData(nav, content, "All data", p, p.body, p.mind);
            return;
        }

        addKeyNumber(sim, ctx, content, p);
        addVitalsRow(sim, ctx, content, p);
        addInfobox(nav, sim, content, p);
        addJournalCard(nav, sim, content, p);
        addRightNow(nav, sim, content, p);
        addIslandLife(nav, sim, content, p);
        addEndsOfLife(sim, content, p);
        addClothesAndStores(sim, content, p);
        addBodySection(nav, sim, content, p);
        addConditions(ctx, content, p);
        addVitalSigns(ctx, content, p);
        addNeeds(ctx, content, p);
        addMind(ctx, content, p);
        addThoughtsSection(nav, sim, content, p, "What they're thinking");
        addDreamsSection(nav, sim, content, p);
        addReflectionsSection(nav, sim, content, p);
        addInnerLifeSection(sim, content, p);
        addCarriedAshore(ctx, content, p);
        addSkills(ctx, content, p);
        addFamilyAndBlood(sim, content, p);
        addOwnAndOwe(sim, content, p);
        addRelationships(nav, sim, content, p);
        addMemories(ctx, content, p);
        addTimeline(nav, sim, content, p);
        addCategoriesFooter(nav, content, p);
        addActions(nav, content, p);
        CodexEntity.allData(nav, content, "All data", p, p.body, p.mind);
    }

    // ------------------------------------------- v1.8.11: swipe / jump chips

    // Swipe thresholds (gesture behaviour, not spacing tokens — named
    // here so the no-raw-literals scan stays green).
    private static final int SWIPE_MIN_DX_DP = 120;
    private static final int SWIPE_MAX_DY_DP = 60;

    /**
     * Swipe between survivors (doc 4.4): left swipe -> next person,
     * right swipe -> previous person, in sim.people order (all
     * people, including the deceased — the roster order). Threshold
     * ~120dp horizontal; ignored when the vertical movement exceeds
     * ~60dp. The listener returns false throughout so vertical
     * scrolling is unaffected.
     */
    private static void addSwipeNavigation(final CodexNav nav, final Sim sim,
            LinearLayout content, final Person p) {
        final Context ctx = nav.context();
        final int thresholdPx = CodexTheme.dp(ctx, SWIPE_MIN_DX_DP);
        final int verticalPx = CodexTheme.dp(ctx, SWIPE_MAX_DY_DP);
        content.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX();
                        downY = e.getY();
                        return false;
                    case MotionEvent.ACTION_UP: {
                        float dx = e.getX() - downX;
                        float dy = e.getY() - downY;
                        if (Math.abs(dy) > verticalPx) return false;
                        if (dx < -thresholdPx) {
                            goToSibling(nav, sim, p, 1);
                        } else if (dx > thresholdPx) {
                            goToSibling(nav, sim, p, -1);
                        }
                        return false;
                    }
                    default:
                        return false;
                }
            }
        });
    }

    /** Next / previous person in sim.people order; clamps at the ends (no wrap). */
    private static void goToSibling(CodexNav nav, Sim sim, Person p, int delta) {
        int index = -1;
        for (int i = 0; i < sim.people.size(); i++) {
            if (sim.people.get(i).id == p.id) {
                index = i;
                break;
            }
        }
        if (index < 0) return;
        int target = index + delta;
        if (target < 0 || target >= sim.people.size()) return;
        nav.go(CodexNav.PAGE_PERSON, sim.people.get(target).id);
    }

    /**
     * Jump chips (doc 4.4) under the header: only titles that exist
     * as sections on THIS page, so every chip names a real section
     * header added by this file. The alive page and the memorial
     * page have different sections, so the list depends on the
     * person's state. Each chip calls nav.scrollToSectionExact with
     * its exact title.
     */
    private static void addJumpChips(final CodexNav nav, LinearLayout content, Person p) {
        Context ctx = nav.context();
        final String[] labels;
        if (p.alive) {
            labels = new String[]{"Infobox", "Right now", "Vitals",
                    "Relationships", "Their log", "All data"};
        } else if (p.departed) {
            labels = new String[]{"Remembered by", "Their log", "All data"};
        } else {
            labels = new String[]{"Final readings", "Remembered by",
                    "Their log", "All data"};
        }
        LinearLayout row = CodexWidgets.jumpChips(ctx, labels,
                new CodexWidgets.JumpListener() {
                    @Override public void onJump(int index) {
                        if (index >= 0 && index < labels.length) {
                            nav.scrollToSectionExact(labels[index]);
                        }
                    }
                });
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(row);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(scroll);
    }

    // ------------------------------------------- v1.8.11: DailyRecord trends

    /**
     * The last two DailyRecord PersonDay rows for one person, as
     * {previous, latest}; either entry is null when the series has
     * no such row (old save, first day, or per-person rows trimmed
     * past the 365-day cap). Rows are scanned in day order, so
     * "latest" is the most recent completed day's row.
     */
    private static DailyRecord.PersonDay[] personDayPair(Sim sim, int personId) {
        DailyRecord.PersonDay previous = null;
        DailyRecord.PersonDay latest = null;
        for (DailyRecord record : sim.dailyRecords) {
            for (DailyRecord.PersonDay row : record.people) {
                if (row.personId == personId) {
                    previous = latest;
                    latest = row;
                }
            }
        }
        return new DailyRecord.PersonDay[]{previous, latest};
    }

    /**
     * Trend arrow for one vital from the DailyRecord pair: "▲ N"
     * when the latest row is up on the previous day's row, "▼ N"
     * when down, "–" when equal or when there is no previous row.
     */
    private static String trendFor(double latest, double previous, boolean hasPrevious) {
        if (!hasPrevious) return "–";
        int delta = (int) Math.round(latest - previous);
        if (delta > 0) return "▲ " + delta;
        if (delta < 0) return "▼ " + (-delta);
        return "–";
    }

    /**
     * The activity word for the summary line: the same word the
     * roster shows for this person (CodexRoster.statusOf, replicated
     * — that method is private): Injured below 50% health or with
     * any body condition, Exploring, Resting, else Working. The
     * summary line only renders on the living page, so the Deceased /
     * Departed branches never fire here; they are kept so the word
     * stays the roster's word if the line is ever reused.
     */
    private static String activityWord(Person p) {
        if (p.departed) return "Departed";
        if (!p.alive) return "Deceased";
        if ((int) Math.round(p.body.overallHealth()) < CodexTheme.VITALS_MAX / 2
                || !p.body.conditions.isEmpty()) return "Injured";
        if (p.activity == Types.Activity.EXPLORE) return "Exploring";
        if (p.activity == Types.Activity.REST || p.activity == Types.Activity.SLEEP
                || p.activity == Types.Activity.WITHDRAWN
                || p.activity == Types.Activity.IDLE) return "Resting";
        return "Working";
    }

    /**
     * Summary-line text (doc 4.3): DATA FRAGMENTS ONLY, never a
     * sentence — health % · activity word · place · derived role,
     * joined with " · ". A missing fragment (no role for a baby) is
     * omitted, not faked.
     */
    private static String summaryText(Sim sim, Person p) {
        StringBuilder sb = new StringBuilder();
        sb.append((int) p.body.overallHealth()).append("%");
        String activity = activityWord(p);
        if (activity != null && !activity.isEmpty()) sb.append(" · ").append(activity);
        String place = WikiUi.pretty(p.location.name());
        if (place != null && !place.isEmpty()) sb.append(" · ").append(place);
        String role = roleFor(sim, p);
        if (role != null && !role.isEmpty()) sb.append(" · ").append(role);
        return sb.toString();
    }

    // ------------------------------------------------------------ text helpers
    // All styling comes from CodexTheme tokens only: faces, sizes,
    // colours, line height and spacing are all token references.

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text == null ? "" : text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    /** Body text sized to its content, for inline spans inside a horizontal row. */
    private static TextView inlineText(Context ctx, String text) {
        TextView tv = bodyText(ctx, text);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static TextView smallText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text == null ? "" : text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TOOLTIP);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static TextView headingText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text == null ? "" : text);
        CodexTheme.setFace(tv, CodexTheme.heading(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    /** Journal-voice line: Fraunces italic, for thoughts and dialogue. */
    private static TextView journalText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text == null ? "" : text);
        CodexTheme.setFace(tv, CodexTheme.journal(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_JOURNAL);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static LinearLayout horizontalRow(Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(CodexTheme.LINE_HAIRLINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.STROKE_1));
        lp.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        v.setLayoutParams(lp);
        return v;
    }

    private static View gap(Context ctx) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.CARD_GAP)));
        return v;
    }

    /** 0-100 bar row: label + Codex vitals bar + mono value. */
    private static LinearLayout barRow(Context ctx, String label, double value, int color) {
        LinearLayout row = horizontalRow(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = (LinearLayout.LayoutParams) row.getLayoutParams();
        rowParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        rowParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        row.setLayoutParams(rowParams);

        TextView k = new TextView(ctx);
        k.setText(label == null ? "" : label);
        CodexTheme.setFace(k, CodexTheme.body(ctx));
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        k.setTextColor(CodexTheme.TEXT_PRIMARY);
        k.setLayoutParams(new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, CodexTheme.SPACE_32 * 3 + CodexTheme.SPACE_12),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(k);

        View bar = CodexWidgets.vitalsBar(ctx, (int) Math.round(value), color);
        LinearLayout.LayoutParams barParams =
                (LinearLayout.LayoutParams) bar.getLayoutParams();
        barParams.width = 0;
        barParams.weight = 1f;
        bar.setLayoutParams(barParams);
        row.addView(bar);

        TextView v = new TextView(ctx);
        v.setText(String.valueOf((int) Math.round(value)));
        CodexTheme.setFace(v, CodexTheme.data(ctx));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        v.setTextColor(CodexTheme.TEXT_SECONDARY);
        v.setGravity(Gravity.END);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_12),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(v);
        return row;
    }

    // ------------------------------------------------------------- colour maps
    // Codex stat colours only (doc 9.3). Thresholds mirror the old
    // WikiUi goodHigh / badHigh bands (60 / 35) and the health bands.

    /** Health value colour: health green at 50+, food amber 25-49, danger below 25. */
    private static int healthColor(double value) {
        if (value >= 50) return CodexTheme.STAT_HEALTH;
        if (value >= CodexTheme.DANGER_THRESHOLD) return CodexTheme.STAT_FOOD;
        return CodexTheme.STAT_DANGER;
    }

    /** "Good when high" bar colour (needs, will to live, mood, hope, morale). */
    private static int goodHighColor(double value) {
        if (value >= 60) return CodexTheme.STAT_HEALTH;
        if (value >= 35) return CodexTheme.STAT_FOOD;
        return CodexTheme.STAT_DANGER;
    }

    /** "Bad when high" bar colour (stress, fear, homesickness, grief). */
    private static int badHighColor(double value) {
        if (value >= 60) return CodexTheme.STAT_DANGER;
        if (value >= 35) return CodexTheme.STAT_FOOD;
        return CodexTheme.STAT_HEALTH;
    }

    /** Log-line type dot colour for an entry category (doc 9.3 mapping). */
    private static int typeColorFor(String category) {
        if (category == null) return CodexTheme.TEXT_PRIMARY;
        if (EventLog.DEATH.equals(category)) return CodexTheme.STAT_DANGER;
        if (EventLog.HEALTH.equals(category)) return CodexTheme.STAT_HEALTH;
        if (EventLog.FOOD.equals(category)) return CodexTheme.STAT_FOOD;
        if (EventLog.WATER.equals(category)) return CodexTheme.STAT_WATER;
        if (EventLog.FIRE.equals(category)) return CodexTheme.STAT_FOOD;
        if (EventLog.THOUGHT.equals(category) || EventLog.DREAM.equals(category)
                || EventLog.MORAL.equals(category) || EventLog.MIND.equals(category)
                || EventLog.SOCIAL.equals(category)) return CodexTheme.STAT_ENERGY;
        if (EventLog.SKILL.equals(category) || EventLog.CRAFT.equals(category)) {
            return CodexTheme.TEXT_PRIMARY;
        }
        return CodexTheme.statColorFor(category);
    }

    // ------------------------------------------------------------------ header

    private static void addHeader(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        int health = (int) p.body.overallHealth();
        CodexWidgets.PortraitState state;
        if (!p.alive) {
            state = CodexWidgets.PortraitState.DECEASED;
        } else if (health < CodexTheme.DANGER_THRESHOLD) {
            state = CodexWidgets.PortraitState.DANGER;
        } else {
            state = CodexWidgets.PortraitState.NORMAL;
        }
        Bitmap portrait = null;
        try {
            portrait = nav.portraitFor(p.fullName());
        } catch (Exception ignored) {
            // No portrait: the glyph tile below stays in its place.
        }
        // Breadcrumb (doc 4.4): "Survivors › <First name>"; "Survivors"
        // is tappable and returns to the roster. The "›" is a
        // character, not a sentence.
        LinearLayout crumb = horizontalRow(ctx);
        crumb.addView(nav.link("Survivors", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(CodexNav.PAGE_ROSTER, 0);
            }
        }));
        TextView crumbRest = inlineText(ctx, " › " + p.firstName);
        crumbRest.setTextColor(CodexTheme.TEXT_MUTED);
        crumb.addView(crumbRest);
        content.addView(crumb);

        // Mockup header: avatar tile LEFT of the name, chips under it.
        LinearLayout headerRow = horizontalRow(ctx);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        View portraitView = CodexWidgets.portraitOrGlyph(ctx, portrait, state);
        int portraitSize = CodexTheme.dp(ctx,
                CodexTheme.SPACE_32 * 2 + CodexTheme.SPACE_8);
        LinearLayout.LayoutParams portraitParams = new LinearLayout.LayoutParams(
                portraitSize, portraitSize);
        portraitParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        portraitView.setLayoutParams(portraitParams);
        portraitView.setContentDescription(p.fullName() + ", "
                + (p.alive ? "alive" : "deceased") + ", health " + health + "%");
        headerRow.addView(portraitView);

        LinearLayout nameCol = new LinearLayout(ctx);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = new TextView(ctx);
        name.setText(p.fullName());
        CodexTheme.setFace(name, CodexTheme.title(ctx));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        name.setTextColor(CodexTheme.TEXT_PRIMARY);
        name.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        name.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        nameCol.addView(name);

        LinearLayout chips = horizontalRow(ctx);
        String role = roleFor(sim, p);
        if (role != null) chips.addView(CodexWidgets.chip(ctx, role));
        chips.addView(CodexWidgets.chip(ctx, dayChipText(sim, p)));
        nameCol.addView(chips);
        headerRow.addView(nameCol);
        // Pulse the portrait when this person's health DECREASED
        // between the last two DailyRecord rows (doc 3.5), and only
        // when the user has not asked for reduced motion.
        // pulsePortrait takes an ImageView: a real portrait is one,
        // the glyph fallback tile is not, so the pulse only applies
        // when a portrait exists. No pulse without two rows to
        // compare (old save, first day).
        if (p.alive && !CodexTheme.reduceMotion(ctx)
                && portraitView instanceof ImageView) {
            DailyRecord.PersonDay[] pair = personDayPair(sim, p.id);
            if (pair[0] != null && pair[1] != null
                    && pair[1].health < pair[0].health) {
                CodexWidgets.pulsePortrait((ImageView) portraitView);
            }
        }
        content.addView(headerRow);

        TextView dateLine = new TextView(ctx);
        // The island time ("8:06 PM") must not split across lines:
        // join the time to its AM/PM with a non-breaking space. The
        // join happens here, at the site — the shared fmtIslandTime
        // keeps its plain space (the harness parses it with a
        // literal-space pattern), so only this rendered line changes.
        dateLine.setText(WikiUi.fmtIslandTime(sim)
                .replace(" AM", "\u00A0AM").replace(" PM", "\u00A0PM") + " · "
                + WikiUi.fmtDate(sim.currentTimeMillis()));
        CodexTheme.setFace(dateLine, CodexTheme.data(ctx));
        dateLine.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        dateLine.setTextColor(CodexTheme.TEXT_MUTED);
        content.addView(dateLine);

        String ageLine = p.ageYears > 0
                ? p.ageYears + " years old · " + p.background
                : "Born on the island · " + p.ageDays + " days old";
        if (p.notes != null && !p.notes.isEmpty()) ageLine += "\n" + p.notes;
        content.addView(bodyText(ctx, ageLine));

        // The player's saved note (old article header) + Edit affordance.
        final String key = "person:" + p.id;
        String note = nav.context().getSharedPreferences(UI_PREFS_NAME,
                Context.MODE_PRIVATE).getString("note:" + key, "");
        if (note != null && !note.isEmpty()) {
            content.addView(smallText(ctx, "Note: " + note));
        }
        content.addView(nav.link("Edit note", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.openNoteEditor(key, p.fullName());
            }
        }));
    }

    /**
     * Role chip (doc 5.3). No engine role field exists (inventory
     * finding b), so the role is DERIVED, never stored:
     * the camp's named specialist title when Civilization has named
     * one (sim.civilization.specialists), else the person's highest
     * skill through Civilization.titleFor (e.g. top FISHING ->
     * "the fisher" -> "Fisher", top SHELTER_BUILDING -> "Builder",
     * top HEALING -> "Healer", top TEACHING -> "Teacher"). No skill
     * above 0 (a baby) -> no role chip. There is no skill for
     * scouting, so the doc's "Scout" example never arises from the
     * engine; the doc's "Medic" is the engine's "Healer".
     */
    private static String roleFor(Sim sim, Person p) {
        String named = sim.civilization.specialists.get(p.id);
        if (named != null && !named.isEmpty()) return displayRole(named);
        Types.Skill best = null;
        double bestValue = 0;
        for (Types.Skill s : Types.Skill.values()) {
            double v = p.skill(s);
            if (v > bestValue) {
                bestValue = v;
                best = s;
            }
        }
        if (best == null) return null;
        return displayRole(Civilization.titleFor(best));
    }

    /** "the fisher" -> "Fisher"; "the fire-keeper" -> "Fire-keeper". */
    private static String displayRole(String title) {
        String t = title == null ? "" : title.trim();
        if (t.toLowerCase(Locale.ROOT).startsWith("the ")) t = t.substring(4);
        if (t.isEmpty()) return t;
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /**
     * "Day N survived". No day_joined field exists in the engine, so:
     * founders arrived on day 1 (the memorial text says so), so their
     * count is the current sim day; island-born babies count from
     * ageDays. The dead show their day of death / sailing instead.
     */
    private static String dayChipText(Sim sim, Person p) {
        if (p.departed) {
            return "Sailed away day " + (p.departedMinute / Sim.DAY_MINUTES + 1);
        }
        if (!p.alive) {
            return "Died day " + (p.deathMinute / Sim.DAY_MINUTES + 1);
        }
        int days = p.ageYears == 0 ? p.ageDays + 1 : sim.dayNumber() + 1;
        return "Day " + days + " survived";
    }

    // ------------------------------------------------------- key number + vitals

    private static void addKeyNumber(Sim sim, Context ctx, LinearLayout content, Person p) {
        int health = (int) p.body.overallHealth();
        int color = health < CodexTheme.DANGER_THRESHOLD
                ? CodexTheme.STAT_DANGER : CodexTheme.statColorFor("health");
        TextView label = new TextView(ctx);
        label.setText("HEALTH");
        CodexTheme.setFace(label, CodexTheme.label(ctx));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        label.setTextColor(CodexTheme.TEXT_MUTED);
        label.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        content.addView(label);
        // Mockup: the big serif number only — no bar under it (the
        // display face is Fraunces; see CodexTheme.display).
        content.addView(CodexWidgets.keyNumber(ctx, health + "%", color));
        // Summary line (doc 4.3) directly under the key number: data
        // fragments only, never a sentence.
        content.addView(CodexWidgets.summaryLine(ctx, summaryText(sim, p)));
    }

    /**
     * Vitals grid (mockup survivor entry): a 2x2 grid of rounded cells,
     * each with a caps label and a big number in the stat colour, plus
     * a trend arrow from the DailyRecord series — the person's latest
     * PersonDay row against the previous day's row for the same person
     * ("▲ N" / "▼ N" / "–"). Water / Food / Energy / Morale trend on
     * hydration / hunger / energy / morale (v1.8.11: PersonDay carries
     * an energy field). No DailyRecord row for this person (old save,
     * first day) reads "–" on every cell.
     */
    private static void addVitalsRow(Sim sim, Context ctx, LinearLayout content, Person p) {
        DailyRecord.PersonDay[] pair = personDayPair(sim, p.id);
        boolean hasPrevious = pair[0] != null && pair[1] != null;
        String waterTrend = hasPrevious
                ? trendFor(pair[1].water, pair[0].water, true) : "–";
        String foodTrend = hasPrevious
                ? trendFor(pair[1].food, pair[0].food, true) : "–";
        String energyTrend = hasPrevious
                ? trendFor(pair[1].energy, pair[0].energy, true) : "–";
        String moraleTrend = hasPrevious
                ? trendFor(pair[1].morale, pair[0].morale, true) : "–";
        LinearLayout row1 = horizontalRow(ctx);
        row1.addView(vitalCell(ctx, "Water",
                String.valueOf((int) p.body.hydration), CodexTheme.STAT_WATER,
                waterTrend, true));
        row1.addView(vitalCell(ctx, "Food",
                String.valueOf((int) p.body.hunger), CodexTheme.STAT_FOOD,
                foodTrend, false));
        content.addView(row1);
        LinearLayout row2 = horizontalRow(ctx);
        row2.addView(vitalCell(ctx, "Energy",
                String.valueOf((int) p.body.energy), CodexTheme.STAT_ENERGY,
                energyTrend, true));
        row2.addView(vitalCell(ctx, "Morale",
                String.valueOf((int) p.mind.morale), CodexTheme.STAT_ENERGY,
                moraleTrend, false));
        content.addView(row2);
    }

    /** One 2x2-grid cell: a vitalCell with half-width weight. */
    private static LinearLayout vitalCell(Context ctx, String label, String value,
            int statColor, String trend, boolean firstInRow) {
        LinearLayout cell = CodexWidgets.vitalCell(ctx, label, value, statColor, trend);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (firstInRow) {
            lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        } else {
            lp.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        }
        cell.setLayoutParams(lp);
        return cell;
    }

    // ------------------------------------------------------------------ infobox

    private static void addInfobox(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        if (p.alive) {
            rows.add(new CodexWidgets.InfoRow("Age", p.ageYears > 0
                    ? p.ageYears + " years old" : p.ageDays + " days old"));
            rows.add(new CodexWidgets.InfoRow("Status", "Alive"));
            rows.add(new CodexWidgets.InfoRow("Health", (int) p.body.overallHealth() + "%"));
            rows.add(new CodexWidgets.InfoRow("Will to live",
                    (int) p.mind.willToLive + " / 100"));
            final Types.Place place = p.location;
            rows.add(new CodexWidgets.InfoRow("At", WikiUi.pretty(place.name()),
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.goPlace(place);
                        }
                    }));
        } else {
            if (p.departed) {
                rows.add(new CodexWidgets.InfoRow("Sailed away",
                        WikiUi.fmtSimMinute(sim, p.departedMinute)));
                rows.add(new CodexWidgets.InfoRow("Cause", "Fate unknown"));
            } else {
                rows.add(new CodexWidgets.InfoRow("Died",
                        WikiUi.fmtSimMinute(sim, p.deathMinute)));
                rows.add(new CodexWidgets.InfoRow("Cause",
                        WikiUi.pretty(p.deathCause == null ? "UNKNOWN" : p.deathCause.name())));
            }
            rows.add(new CodexWidgets.InfoRow("Age at death", p.ageYears > 0
                    ? p.ageYears + " years" : p.ageDays + " days"));
            for (Decomposition.Grave g : sim.decomposition.graves) {
                if (g.personId == p.id) {
                    rows.add(new CodexWidgets.InfoRow("Grave",
                            Decomposition.graveDescription(sim, g)));
                    break;
                }
            }
        }
        rows.add(new CodexWidgets.InfoRow("Origin",
                p.background == null || p.background.isEmpty() ? "—" : p.background));
        rows.add(new CodexWidgets.InfoRow("Skills", topSkillsLine(p)));
        rows.add(new CodexWidgets.InfoRow("Carrying", carryingLine(sim, p)));
        String relLine = relationshipsLine(sim, p);
        final Person closest = closestPerson(sim, p);
        if (closest != null) {
            rows.add(new CodexWidgets.InfoRow("Relationships", relLine,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_PERSON, closest.id);
                        }
                    }));
        } else {
            rows.add(new CodexWidgets.InfoRow("Relationships", relLine));
        }
        LinearLayout card = CodexWidgets.infobox(ctx, rows);
        // Mockup: the "INFOBOX" label sits at the top inside the card.
        card.addView(CodexWidgets.sectionHeader(ctx, "Infobox"), 0);
        // Mockup: trait chips live inside the infobox card, below the
        // rows — not in a separate "Traits" section.
        List<String> traits = traitList(p);
        if (!traits.isEmpty()) {
            card.addView(divider(ctx));
            CodexWidgets.ChipFlowRow chipRow = new CodexWidgets.ChipFlowRow(ctx,
                    CodexTheme.dp(ctx, CodexTheme.SPACE_8));
            for (String trait : traits) {
                chipRow.addView(CodexWidgets.chip(ctx, trait));
            }
            chipRow.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            card.addView(chipRow);
        }
        content.addView(card);
    }

    /** Top three skills by value, best first ("Fishing 42 · Cooking 18"). */
    private static String topSkillsLine(Person p) {
        List<Types.Skill> order = new ArrayList<>(Arrays.asList(Types.Skill.values()));
        Collections.sort(order, new Comparator<Types.Skill>() {
            @Override public int compare(Types.Skill a, Types.Skill b) {
                return Double.compare(p.skill(b), p.skill(a));
            }
        });
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (Types.Skill s : order) {
            if (p.skill(s) <= 0 || shown >= 3) continue;
            if (shown > 0) sb.append(" · ");
            sb.append(WikiUi.pretty(s.name())).append(" ").append((int) p.skill(s));
            shown++;
        }
        return shown == 0 ? "None yet" : sb.toString();
    }

    /** Tools this person owns (the "What they own & owe" source). */
    private static String carryingLine(Sim sim, Person p) {
        StringBuilder sb = new StringBuilder();
        for (Tool t : sim.island.tools) {
            if (t.ownerId != p.id) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(WikiUi.pretty(t.type.name()));
        }
        return sb.length() == 0 ? "Nothing carried" : sb.toString();
    }

    private static Person closestPerson(Sim sim, Person p) {
        Person best = null;
        double bestAffinity = Double.NEGATIVE_INFINITY;
        for (Person other : sim.people) {
            if (other.id == p.id) continue;
            double a = p.affinityTo(other.id);
            if (a > bestAffinity) {
                bestAffinity = a;
                best = other;
            }
        }
        return best;
    }

    private static String relationshipsLine(Sim sim, Person p) {
        int count = 0;
        for (Person other : sim.people) {
            if (other.id != p.id) count++;
        }
        if (count == 0) return "No one else on the island.";
        Person closest = closestPerson(sim, p);
        if (closest == null) return count + " people";
        return count + " people · closest: " + closest.firstName
                + " (" + WikiUi.affinityWord(p.affinityTo(closest.id)) + ")";
    }

    // -------------------------------------------------------------------- traits

    /**
     * Traits (doc 5.3). The engine has no trait list: the real
     * traits are the boolean flags on Person (diabetic, asthmatic,
     * smoker, shellfish allergy, bad knees, needs glasses, quick
     * temper, pregnant) plus the first three Personality habits.
     * Rendered inside the infobox card (mockup), not as a section.
     */
    private static List<String> traitList(Person p) {
        List<String> traits = new ArrayList<>();
        if (p.diabetic) traits.add("Type 2 diabetes");
        if (p.asthmatic) traits.add("Asthma");
        if (p.smoker) traits.add("Smoker");
        if (p.shellfishAllergy) traits.add("Shellfish allergy");
        if (p.badKnees) traits.add("Bad knees");
        if (p.needsGlasses) traits.add("Needs glasses");
        if (p.quickTemper) traits.add("Quick temper");
        if (p.pregnant && p.alive) traits.add("Pregnant");
        if (p.mind.personality != null) {
            for (int i = 0; i < Math.min(3, p.mind.personality.habits.size()); i++) {
                traits.add(p.mind.personality.habits.get(i));
            }
        }
        return traits;
    }

    /**
     * JOURNAL card (mockup): the newest visible personal log entry in
     * its own card — "JOURNAL" label, mono "D14 · 6:20 PM" time, then the
     * entry in Fraunces italic with the person's name in ember. Skipped
     * when the person has no visible log entry yet (the "Their log"
     * timeline below already covers the empty case).
     */
    private static void addJournalCard(final CodexNav nav, Sim sim,
            LinearLayout content, final Person p) {
        Context ctx = nav.context();
        EventLog.Entry latest = null;
        List<EventLog.Entry> entries = new java.util.ArrayList<>(sim.log.entries());
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.personId == p.id && Aliveness.isWakingEntryVisible(sim, e)) {
                latest = e;
                break;
            }
        }
        if (latest == null) {
            return;
        }
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.sectionHeader(ctx, "Journal"));
        TextView time = new TextView(ctx);
        time.setText(dayTimeChip(sim, latest.minute));
        CodexTheme.setFace(time, CodexTheme.data(ctx));
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        time.setTextColor(CodexTheme.TEXT_MUTED);
        card.addView(time);
        String journal = formatJournalEntry(p, latest);
        SpannableString ss = new SpannableString(journal);
        int nameAt = journal.indexOf(p.firstName);
        if (nameAt >= 0) {
            ss.setSpan(new ClickableSpan() {
                @Override public void onClick(View widget) {
                    nav.go(CodexNav.PAGE_PERSON, p.id);
                }

                @Override public void updateDrawState(TextPaint ds) {
                    ds.setColor(CodexTheme.ACCENT_EMBER);
                    ds.setUnderlineText(true);
                }
            }, nameAt, nameAt + p.firstName.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView text = new TextView(ctx);
        text.setText(ss);
        CodexTheme.setFace(text, CodexTheme.journal(ctx));
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_JOURNAL);
        text.setTextColor(CodexTheme.TEXT_PRIMARY);
        text.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        text.setMovementMethod(LinkMovementMethod.getInstance());
        text.setHighlightColor(android.graphics.Color.TRANSPARENT);
        text.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(text);
        content.addView(card);
    }

    /** Log-line time chip (mockup): "D14 · 6:20 PM" — day + 12-hour time
     *  with AM/PM (v1.8.9). */
    private static String dayTimeChip(Sim sim, long minute) {
        long day = minute / Sim.DAY_MINUTES;
        int hour = sim.hourOfMinute(minute);
        int min = sim.minuteOfMinute(minute);
        return "D" + (day + 1) + " · " + WikiUi.clock12(hour, min);
    }

    /**
     * One log entry in journal voice: thought / dream / moral lines in
     * their own first-person forms, otherwise "Name — text" (or the
     * text as-is when it already starts with the person's name).
     */
    private static String formatJournalEntry(Person entryPerson, EventLog.Entry e) {
        String text = e.text == null ? "" : e.text;
        if (EventLog.THOUGHT.equals(e.category)) {
            return entryPerson.firstName + " thinks: \u201c" + text + "\u201d";
        } else if (EventLog.DREAM.equals(e.category)) {
            return entryPerson.firstName + " dreams: \u201c" + text + "\u201d";
        } else if (EventLog.MORAL.equals(e.category)) {
            return entryPerson.firstName + " — " + text;
        } else if (text.startsWith(entryPerson.firstName + " ")
                || text.startsWith(entryPerson.firstName + "'s")) {
            return text;
        } else {
            return entryPerson.firstName + " — " + text;
        }
    }

    // ----------------------------------------------------------------- right now

    private static void addRightNow(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Right now"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        String detail = p.activityDetail != null && !p.activityDetail.isEmpty()
                ? p.firstName + " " + p.activityDetail
                : p.firstName + " is "
                        + WikiUi.pretty(p.activity.name()).toLowerCase(Locale.ROOT) + ".";
        card.addView(bodyText(ctx, detail));

        LinearLayout locRow = horizontalRow(ctx);
        locRow.addView(inlineText(ctx, "At the "));
        locRow.addView(nav.placeLink(p.location));
        TextView health = inlineText(ctx, " · health " + (int) p.body.overallHealth() + "% · "
                + p.worstConditionText());
        health.setTextColor(CodexTheme.TEXT_SECONDARY);
        locRow.addView(health);
        card.addView(locRow);

        if (p.pregnant && p.alive) {
            long dueDay = p.dueMinute >= 0 ? p.dueMinute / Sim.DAY_MINUTES + 1 : -1;
            card.addView(bodyText(ctx, "Expecting a baby"
                    + (dueDay > 0 ? " — due around day " + dueDay + "." : ".")));
        }
        addFamilyRow(nav, card, "Mother of ", sim.getPerson(p.babyId));
        addFamilyRow(nav, card, "Child of ", sim.getPerson(p.motherId));
        addFamilyRow(nav, card, "Child of ", sim.getPerson(p.fatherId));
        if (p.married && p.partnerId >= 0) {
            Person partner = sim.getPerson(p.partnerId);
            if (partner != null && partner.alive) {
                LinearLayout row = horizontalRow(ctx);
                row.addView(inlineText(ctx, "Married to "));
                row.addView(nav.personLink(partner));
                TextView d = inlineText(ctx,
                        " — wed day " + (p.weddingMinute / Sim.DAY_MINUTES + 1) + ".");
                d.setTextColor(CodexTheme.TEXT_SECONDARY);
                row.addView(d);
                card.addView(row);
            }
        }
        if (p.exiled) {
            card.addView(bodyText(ctx, "Exiled from the camp since day "
                    + (p.exileMinute / Sim.DAY_MINUTES + 1)
                    + " — living alone at the cliffs."));
        }

        card.addView(divider(ctx));
        String sentence = Aliveness.activitySentence(sim, p);
        if (sentence == null || sentence.isEmpty()) {
            sentence = p.firstName + " is here on the island.";
        }
        card.addView(bodyText(ctx, joinDoingWhy(sentence, Aliveness.activityWhy(sim, p))));

        Thought latest = null;
        for (int i = p.mind.thoughts.size() - 1; i >= 0; i--) {
            Thought t = p.mind.thoughts.get(i);
            if (Aliveness.isThoughtVisible(sim, p, t)) {
                latest = t;
                break;
            }
        }
        if (latest != null && latest.text != null && !latest.text.isEmpty()) {
            card.addView(journalText(ctx,
                    p.firstName + " thinks: \u201c" + latest.text + "\u201d"));
        }

        final Person companion = Aliveness.talkingPartner(sim, p);
        List<Dialogue> dialogues = companion == null
                ? new ArrayList<Dialogue>()
                : Aliveness.recentDialoguesWith(sim, p.id, companion.id, DIALOGUES_CAP);
        List<Dialogue> visible = new ArrayList<>();
        for (Dialogue d : dialogues) {
            if (Aliveness.isDialogueVisible(sim, d)) visible.add(d);
        }
        if (companion == null) {
            card.addView(bodyText(ctx, "Alone right now."));
        } else if (visible.isEmpty()) {
            LinearLayout row = horizontalRow(ctx);
            row.addView(inlineText(ctx, "With "));
            row.addView(nav.personLink(companion));
            row.addView(inlineText(ctx, " right now."));
            card.addView(row);
        } else {
            LinearLayout row = horizontalRow(ctx);
            row.addView(inlineText(ctx, "Talking with "));
            row.addView(nav.personLink(companion));
            row.addView(inlineText(ctx, ":"));
            card.addView(row);
            for (Dialogue d : visible) {
                if (d == null || d.lines == null || d.lines.isEmpty()) continue;
                card.addView(smallText(ctx, WikiUi.fmtSimMinute(sim, d.minute)));
                for (int i = 0; i < d.lines.size(); i++) {
                    String line = d.lines.get(i);
                    if (line == null || line.isEmpty()) continue;
                    int speakerId = (i % 2 == 0) ? d.speakerId : d.listenerId;
                    Person speaker = sim.getPerson(speakerId);
                    String who = speaker == null ? "Someone" : speaker.firstName;
                    card.addView(bodyText(ctx, who + ": \u201c" + line + "\u201d"));
                }
            }
        }

        List<EventLog.Entry> moments = new ArrayList<>();
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (EventLog.MOMENT.equals(e.category) && e.personId == p.id) moments.add(e);
        }
        if (!moments.isEmpty()) {
            card.addView(smallText(ctx, "Small moments:"));
            HashSet<String> seen = new HashSet<>();
            int shown = 0;
            for (int i = moments.size() - 1; i >= 0 && shown < MOMENTS_CAP; i--) {
                EventLog.Entry m = moments.get(i);
                if (!Aliveness.isWakingEntryVisible(sim, m)) continue;
                if (m.text == null || m.text.isEmpty() || !seen.add(m.text)) continue;
                shown++;
                card.addView(bodyText(ctx, "\u2022 " + m.text));
            }
        }
        content.addView(card);
    }

    private static void addFamilyRow(CodexNav nav, LinearLayout card, String label, Person other) {
        if (other == null) return;
        Context ctx = nav.context();
        LinearLayout row = horizontalRow(ctx);
        row.addView(inlineText(ctx, label));
        row.addView(nav.personLink(other));
        card.addView(row);
    }

    /** Copied from MainActivity.joinDoingWhy (private there): a
     *  "because / so / to" why joins with a comma, a full-sentence why
     *  joins after a period. */
    private static String joinDoingWhy(String sentence, String why) {
        String s = sentence == null ? "" : sentence.trim();
        if (s.isEmpty()) s = "is here on the island.";
        if (why == null || why.trim().isEmpty()) {
            return s.endsWith(".") ? s : s + ".";
        }
        String w = why.trim();
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        String lw = w.toLowerCase(Locale.ROOT);
        String joined = (lw.startsWith("because") || lw.startsWith("so ") || lw.startsWith("to "))
                ? s + ", " + w
                : s + ". " + Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return joined.endsWith(".") ? joined : joined + ".";
    }

    // -------------------------------------------------------------- island life

    private static void addIslandLife(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        StringBuilder islandLife = new StringBuilder();
        if (Sim.V17_G2_FAITH_ART) appendIslandLifeLine(islandLife, sim.faithArt.summary(sim, p));
        appendIslandLifeLine(islandLife, sim.livelihood.summary(sim, p));
        if (Sim.V17_G5_NIGHT_SENSES) appendIslandLifeLine(islandLife, sim.nightSenses.summary(sim, p));
        if (Sim.V17_G6_LOVE_GRIEF_POWER) appendIslandLifeLine(islandLife, sim.loveGriefPower.summary(sim, p));
        if (Sim.V18_G6_PLAY) appendIslandLifeLine(islandLife, sim.play.summary(sim, p));
        if (Sim.V18_G5_MIND_DEPTHS) appendIslandLifeLine(islandLife, sim.mindDepths.summary(sim, p));
        if (Sim.V18_G2_SKY_TIME) appendIslandLifeLine(islandLife, sim.skyTime.summary(sim, p));
        if (Sim.V18_G3_ARRIVALS) appendIslandLifeLine(islandLife, arrivalsPersonLine(sim, p));
        if (Sim.V18_G4_ECOLOGY) appendIslandLifeLine(islandLife, sim.ecology.summary(sim, p));
        // Not in the old join (Civilization is gated off, V18_G1 false),
        // but its summary is the only place the named-specialist line
        // lives; it returns "" while nothing applies, so it adds nothing
        // until the gate opens.
        appendIslandLifeLine(islandLife, sim.civilization.summary(sim, p));
        if (Sim.V19_G1_SACRED) appendIslandLifeLine(islandLife, sim.sacredObjects.summary(sim, p));
        if (Sim.V19_G2_NEW_PEOPLE) appendIslandLifeLine(islandLife, sim.newPeople.summary(sim, p));
        if (Sim.V19_G3_WAR_SHADOW) appendIslandLifeLine(islandLife, sim.warShadow.summary(sim, p));
        if (Sim.V19_G5_INVISIBLE) appendIslandLifeLine(islandLife, sim.invisibleWorld.summary(sim, p));
        if (Sim.VLONG_L3_TREATMENT) appendIslandLifeLine(islandLife, sim.treatment.summary(sim, p));
        if (Sim.VLONG_L4_PAIRS) appendIslandLifeLine(islandLife, sim.pairFormation.summary(sim, p));
        if (islandLife.length() == 0) return;
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Island life"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(bodyText(ctx, islandLife.toString().trim()));
        content.addView(card);
    }

    private static void appendIslandLifeLine(StringBuilder sb, String line) {
        if (line == null || line.trim().isEmpty()) return;
        if (sb.length() > 0) sb.append(" ");
        sb.append(line.trim());
        if (!line.trim().endsWith(".")) sb.append(".");
    }

    /** Copied from MainActivity.arrivalsPersonLine (private there). */
    private static String arrivalsPersonLine(Sim sim, Person p) {
        if (sim.arrivals.isQuarantined(p.id)) {
            return "Quarantined at the cove — arrived ill, kept apart so the sickness does not run through camp";
        }
        for (com.castaway.sim.engine.Arrivals.Visit v : sim.arrivals.visitors) {
            if (v.personId == p.id) {
                if ("researcher".equals(v.kind)) {
                    return "Visiting from a research vessel, studying the island before sailing on";
                }
                return "Visiting from a fishing boat, trading fish for fruit before sailing on";
            }
        }
        if (p.departed) {
            return "Left the island on a rescue ship, on day " + (p.departedMinute / Sim.DAY_MINUTES + 1);
        }
        if (sim.arrivals.arrivalIds.contains(p.id)) {
            String bg = (p.background == null || p.background.isEmpty()) ? "" : " — " + p.background;
            return "Came to this island by sea, and stayed" + bg;
        }
        return null;
    }

    private static void addEndsOfLife(Sim sim, LinearLayout content, Person p) {
        if (!Sim.V17_G1_ENDS_OF_LIFE) return;
        String endsTitle = sim.endsOfLife.sectionTitle(p);
        String endsSummary = sim.endsOfLife.summary(sim, p);
        if (endsTitle == null || endsTitle.isEmpty()
                || endsSummary == null || endsSummary.isEmpty()) return;
        Context ctx = content.getContext();
        content.addView(CodexWidgets.sectionHeader(ctx, endsTitle));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(bodyText(ctx, endsSummary));
        content.addView(card);
    }

    // ---------------------------------------------------------- clothes & stores

    private static void addClothesAndStores(Sim sim, LinearLayout content, Person p) {
        Context ctx = content.getContext();
        content.addView(CodexWidgets.sectionHeader(ctx, "Clothes & stores"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(bodyText(ctx, Clothing.outfitSummary(p) + "."));
        double pain = Pain.level(sim, p);
        if (pain > 0) {
            card.addView(bodyText(ctx, "In pain (" + (int) pain + " / 100)"
                    + (pain >= 50 ? " — too much to work." : ".")));
        }
        StringBuilder immune = new StringBuilder(
                "Immune strength " + (int) p.body.immuneStrength + " / 100");
        if (!p.body.immunities.isEmpty()) {
            immune.append(" · immune to ");
            for (int i = 0; i < p.body.immunities.size(); i++) {
                if (i > 0) immune.append(", ");
                immune.append(p.body.immunities.get(i));
            }
        }
        card.addView(bodyText(ctx, immune.toString() + "."));
        card.addView(bodyText(ctx, "Personal store: " + Planning.describeStores(sim, p) + "."));
        String slow = sim.slowSickness.summary(sim, p);
        if (slow != null && !slow.isEmpty()) {
            card.addView(bodyText(ctx, slow));
        }
        for (Disease.Infection inf : sim.disease.active) {
            if (inf.personId == p.id && inf.manifested) {
                card.addView(bodyText(ctx, "Ill with "
                        + WikiUi.pretty(inf.kind.name()).toLowerCase(Locale.ROOT)
                        + " — " + inf.source + "."));
            }
        }
        content.addView(card);
    }

    // ------------------------------------------------------------ body diagram

    private static void addBodySection(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Body — tap a part"));
        final BodyDiagramView diagram = new BodyDiagramView(ctx);
        diagram.setPerson(p);
        // 330dp in the old page; token arithmetic lands on 328dp.
        diagram.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.SPACE_32 * 10 + CodexTheme.SPACE_8)));
        final LinearLayout partDetail = new LinearLayout(ctx);
        partDetail.setOrientation(LinearLayout.VERTICAL);
        final Sim simRef = sim;
        final Person personRef = p;
        diagram.setOnPartSelected(new BodyDiagramView.OnPartSelected() {
            @Override public void onPartSelected(String title, BodyPart[] parts) {
                showPartDetail(simRef, personRef, partDetail, title, parts);
            }
        });
        content.addView(diagram);
        content.addView(partDetail);
        // Default selection: the worst part group, so the panel is never empty.
        diagram.selectRegion(worstRegionIndex(p));
    }

    /** Index of the body-diagram region holding the worst part.
     *  Indices mirror BodyDiagramView's region order (copied from
     *  MainActivity.worstRegionIndex): 0 eyes, 1 nose, 2 mouth & teeth,
     *  3 ears, 4 head, 5 neck, 6 chest, 7 abdomen, 8/9 arms, 10/11
     *  hands, 12/13 legs, 14/15 feet, 16 skin. */
    private static int worstRegionIndex(Person p) {
        double worst = 100;
        BodyPart worstPart = null;
        for (BodyPart part : BodyPart.ALL) {
            double c = p.body.partCondition(part);
            if (c < worst) {
                worst = c;
                worstPart = part;
            }
        }
        if (worstPart == null || worst >= 100) return 6; // chest
        String n = worstPart.name();
        if (n.startsWith("EYE_")) return 0;
        if (n.equals("NOSE")) return 1;
        if (n.equals("MOUTH") || n.equals("TONGUE") || n.startsWith("TOOTH_")) return 2;
        if (n.startsWith("EAR_")) return 3;
        if (n.equals("HEAD") || n.equals("BRAIN")) return 4;
        if (n.equals("NECK")) return 5;
        if (n.equals("CHEST") || n.equals("HEART") || n.startsWith("LUNG_")) return 6;
        if (n.equals("ABDOMEN") || n.equals("LIVER") || n.equals("STOMACH")
                || n.equals("INTESTINES") || n.equals("KIDNEYS") || n.equals("BLADDER")
                || n.equals("SPINE") || n.equals("PELVIS")) return 7;
        if (n.equals("SKIN")) return 16;
        if (n.contains("_LEFT") || n.contains("L_")) {
            if (n.contains("ARM") || n.contains("FOREARM")) return 8;
            if (n.contains("HAND") || n.startsWith("FINGER_L")) return 10;
            if (n.contains("THIGH") || n.contains("SHIN")) return 12;
            if (n.contains("FOOT") || n.startsWith("TOE_L")) return 14;
        }
        if (n.contains("ARM") || n.contains("FOREARM")) return 9;
        if (n.contains("HAND") || n.startsWith("FINGER_R")) return 11;
        if (n.contains("THIGH") || n.contains("SHIN")) return 13;
        if (n.contains("FOOT") || n.startsWith("TOE_R")) return 15;
        return 6;
    }

    /**
     * Part-detail panel under the diagram (copied from
     * MainActivity.showPartDetail, which builds a panel, not a dialog:
     * region title + per-part condition rows + conditions touching
     * those parts + the teeth special for the mouth region).
     */
    private static void showPartDetail(Sim sim, Person p, LinearLayout partDetail,
            String title, BodyPart[] parts) {
        Context ctx = partDetail.getContext();
        partDetail.removeAllViews();
        partDetail.addView(headingText(ctx, title));
        for (BodyPart part : parts) {
            double c = p.body.partCondition(part);
            LinearLayout row = horizontalRow(ctx);
            TextView name = bodyText(ctx, part.displayName);
            name.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(name);
            TextView val = new TextView(ctx);
            val.setText((int) c + "%");
            CodexTheme.setFace(val, CodexTheme.heading(ctx));
            val.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            val.setTextColor(healthColor(c));
            row.addView(val);
            partDetail.addView(row);
        }
        for (BodyCondition cond : p.body.conditions) {
            if (cond.part == null) continue;
            for (BodyPart part : parts) {
                if (cond.part == part) {
                    partDetail.addView(smallText(ctx,
                            WikiUi.pretty(cond.type.name()) + " — " + cond.part.displayName
                            + " · severity " + (int) cond.severity + "%"
                            + (cond.note != null && !cond.note.isEmpty()
                                    ? " — " + cond.note : "")));
                    break;
                }
            }
        }
        if (title != null && title.contains("teeth")) {
            int hurt = 0;
            List<BodyPart> badTeeth = new ArrayList<>();
            for (BodyPart part : BodyPart.ALL) {
                if (!part.isTooth()) continue;
                double c = p.body.partCondition(part);
                if (c < 100) {
                    hurt++;
                    badTeeth.add(part);
                }
            }
            partDetail.addView(smallText(ctx, (TEETH_TOTAL - hurt) + " of " + TEETH_TOTAL
                    + " teeth healthy."));
            Collections.sort(badTeeth, new Comparator<BodyPart>() {
                @Override public int compare(BodyPart a, BodyPart b) {
                    return Double.compare(p.body.partCondition(a), p.body.partCondition(b));
                }
            });
            for (int i = 0; i < Math.min(TEETH_SHOWN, badTeeth.size()); i++) {
                BodyPart t = badTeeth.get(i);
                partDetail.addView(smallText(ctx,
                        t.displayName + " — " + (int) p.body.partCondition(t) + "%"));
            }
        }
    }

    // -------------------------------------------------- conditions / vitals / needs

    private static void addConditions(Context ctx, LinearLayout content, Person p) {
        if (p.body.conditions.isEmpty()) return;
        content.addView(CodexWidgets.sectionHeader(ctx, "Conditions"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (BodyCondition c : p.body.conditions) {
            String line = WikiUi.pretty(c.type.name())
                    + (c.part != null ? " — " + c.part.displayName : "")
                    + " · severity " + (int) c.severity + "%"
                    + (c.treated ? " · being treated" : " · untreated")
                    + (c.note != null && !c.note.isEmpty() ? " — " + c.note : "");
            card.addView(bodyText(ctx, line));
        }
        content.addView(card);
    }

    private static void addVitalSigns(Context ctx, LinearLayout content, Person p) {
        content.addView(CodexWidgets.sectionHeader(ctx, "Vitals"));
        Body b = p.body;
        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        rows.add(new CodexWidgets.InfoRow("Core temp", Units.temp(b.coreTempC)));
        rows.add(new CodexWidgets.InfoRow("Heart rate", (int) b.heartRate + " bpm"));
        rows.add(new CodexWidgets.InfoRow("Blood pressure",
                (int) b.systolic + " / " + (int) b.diastolic));
        rows.add(new CodexWidgets.InfoRow("Blood sugar", (int) b.bloodSugar + " mg/dL"));
        rows.add(new CodexWidgets.InfoRow("Hydration", (int) b.hydration + "%"));
        rows.add(new CodexWidgets.InfoRow("Blood oxygen", (int) b.bloodOxygen + "%"));
        rows.add(new CodexWidgets.InfoRow("Energy", (int) b.energy + "%"));
        content.addView(CodexWidgets.infobox(ctx, rows));
    }

    private static void addNeeds(Context ctx, LinearLayout content, Person p) {
        content.addView(CodexWidgets.sectionHeader(ctx, "Needs (100 = satisfied)"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        Body b = p.body;
        card.addView(barRow(ctx, "Hunger", b.hunger, goodHighColor(b.hunger)));
        card.addView(barRow(ctx, "Thirst", b.thirst, goodHighColor(b.thirst)));
        card.addView(barRow(ctx, "Sleep", b.sleep, goodHighColor(b.sleep)));
        card.addView(barRow(ctx, "Warmth", b.warmth, goodHighColor(b.warmth)));
        card.addView(barRow(ctx, "Shelter", b.shelter, goodHighColor(b.shelter)));
        card.addView(barRow(ctx, "Safety", b.safety, goodHighColor(b.safety)));
        card.addView(barRow(ctx, "Social", b.social, goodHighColor(b.social)));
        card.addView(barRow(ctx, "Hygiene", b.hygiene, goodHighColor(b.hygiene)));
        card.addView(barRow(ctx, "Comfort", b.comfort, goodHighColor(b.comfort)));
        content.addView(card);
    }

    private static void addMind(Context ctx, LinearLayout content, Person p) {
        content.addView(CodexWidgets.sectionHeader(ctx, "Mind"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        final double will = p.mind.willToLive;
        TextView willTitle = headingText(ctx, "Will to live — " + (int) will + " / 100");
        card.addView(willTitle);
        card.addView(barRow(ctx, "", will, goodHighColor(will)));
        String willNote;
        if (p.mind.hasGivenUp()) willNote = "Has given up. Barely trying any more.";
        else if (p.mind.isWithdrawing()) {
            willNote = "Withdrawing — eating less, keeping away from the others.";
        } else if (will < 50) willNote = "Hope is wearing thin.";
        else willNote = "Still holding on.";
        card.addView(smallText(ctx, willNote));
        card.addView(divider(ctx));
        card.addView(barRow(ctx, "Mood", p.mind.mood, goodHighColor(p.mind.mood)));
        card.addView(barRow(ctx, "Stress", p.mind.stress, badHighColor(p.mind.stress)));
        card.addView(barRow(ctx, "Fear", p.mind.fear, badHighColor(p.mind.fear)));
        card.addView(barRow(ctx, "Hope", p.mind.hope, goodHighColor(p.mind.hope)));
        card.addView(barRow(ctx, "Morale", p.mind.morale, goodHighColor(p.mind.morale)));
        card.addView(barRow(ctx, "Homesick", p.mind.homesickness, badHighColor(p.mind.homesickness)));
        card.addView(barRow(ctx, "Grief", p.mind.grief, badHighColor(p.mind.grief)));
        content.addView(card);
    }

    // ------------------------------------------- thoughts / dreams / reflections

    private static void addThoughtsSection(CodexNav nav, Sim sim, LinearLayout content,
            Person p, String title) {
        if (p.mind.thoughts.isEmpty()) return;
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, title));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        HashSet<String> seen = new HashSet<>();
        int shown = 0;
        for (int i = p.mind.thoughts.size() - 1; i >= 0 && shown < THOUGHTS_CAP; i--) {
            Thought t = p.mind.thoughts.get(i);
            if (!Aliveness.isThoughtVisible(sim, p, t)) continue;
            if (!seen.add(t.text)) continue;
            shown++;
            card.addView(CodexWidgets.logLine(ctx, WikiUi.fmtSimMinute(sim, t.minute),
                    "\u201c" + t.text + "\u201d", CodexTheme.STAT_ENERGY));
        }
        content.addView(card);
    }

    private static void addDreamsSection(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        List<EventLog.Entry> dreams = new ArrayList<>();
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (EventLog.DREAM.equals(e.category) && e.personId == p.id) dreams.add(e);
        }
        if (dreams.isEmpty()) return;
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Dreams"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        HashSet<String> seen = new HashSet<>();
        int shown = 0;
        for (int i = dreams.size() - 1; i >= 0 && shown < DREAMS_CAP; i--) {
            EventLog.Entry d = dreams.get(i);
            if (!seen.add(d.text)) continue;
            shown++;
            card.addView(CodexWidgets.logLine(ctx, WikiUi.fmtSimMinute(sim, d.minute),
                    "\u201c" + d.text + "\u201d", CodexTheme.STAT_ENERGY));
        }
        content.addView(card);
    }

    private static void addReflectionsSection(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        List<Thought> reflections = new ArrayList<>();
        for (Thought t : p.mind.thoughts) {
            if ("reflection".equals(t.trigger)) reflections.add(t);
        }
        if (reflections.isEmpty()) return;
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Reflections"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        HashSet<String> seen = new HashSet<>();
        int shown = 0;
        for (int i = reflections.size() - 1; i >= 0 && shown < REFLECTIONS_CAP; i--) {
            Thought t = reflections.get(i);
            if (!seen.add(t.text)) continue;
            shown++;
            card.addView(CodexWidgets.logLine(ctx, WikiUi.fmtSimMinute(sim, t.minute),
                    "\u201c" + t.text + "\u201d", CodexTheme.STAT_ENERGY));
        }
        content.addView(card);
    }

    // ---------------------------------------------------------------- inner life

    private static void addInnerLifeSection(Sim sim, LinearLayout content, Person p) {
        if (p.ageYears == 0) return;
        Personality pe = p.mind.personality;
        List<Conflict> conflicts = sim.relationships.conflictsFor(sim, p);
        if (pe == null || (pe.fears.isEmpty() && pe.desires.isEmpty() && conflicts.isEmpty())) {
            return;
        }
        Context ctx = content.getContext();
        content.addView(CodexWidgets.sectionHeader(ctx, "Who they are"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        String[] valueNames = {"family", "faith", "loyalty", "ambition", "freedom", "kindness"};
        double[] valueScores = {pe.family, pe.faith, pe.loyalty, pe.ambition, pe.freedom, pe.kindness};
        int best = 0, second = 1;
        for (int i = 0; i < valueScores.length; i++) {
            if (valueScores[i] > valueScores[best]) {
                second = best;
                best = i;
            } else if (i != best && valueScores[i] > valueScores[second]) {
                second = i;
            }
        }
        card.addView(bodyText(ctx, "Values " + valueNames[best] + " and " + valueNames[second]
                + " most. Attachment: " + pe.attachment + "."));
        if (!pe.fears.isEmpty()) {
            card.addView(bodyText(ctx, "Afraid of: " + pe.fears.get(0) + "."));
        }
        if (!pe.desires.isEmpty()) {
            card.addView(bodyText(ctx, "Wants: " + pe.desires.get(0) + "."));
        }
        if (!pe.marks.isEmpty()) {
            for (Personality.Mark mk : pe.marks) {
                card.addView(bodyText(ctx, "Carries: " + mk.text));
            }
        }
        content.addView(card);
        if (!conflicts.isEmpty()) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Inner conflicts"));
            LinearLayout cc = CodexWidgets.entryCard(ctx);
            for (Conflict c : conflicts) {
                cc.addView(bodyText(ctx, c.name + " — " + c.describe(p)));
            }
            content.addView(cc);
        }
    }

    // ------------------------------------------- carried ashore / skills / family

    private static void addCarriedAshore(Context ctx, LinearLayout content, Person p) {
        List<String> supplies = new ArrayList<>();
        if (p.metforminPills > 0) supplies.add(p.metforminPills + " metformin pills");
        if (p.inhalerPuffs > 0) supplies.add(p.inhalerPuffs + " inhaler puffs");
        if (p.cigarettes > 0) supplies.add(p.cigarettes + " cigarettes");
        if (p.hasEpiPen) supplies.add("1 EpiPen");
        if (p.hasGlasses) supplies.add("reading glasses");
        if (p.diabetic) supplies.add("type 2 diabetes");
        if (p.asthmatic) supplies.add("asthma");
        if (p.smoker) supplies.add("smoker");
        if (p.shellfishAllergy) supplies.add("shellfish allergy");
        if (p.badKnees) supplies.add("bad knees");
        if (supplies.isEmpty()) return;
        content.addView(CodexWidgets.sectionHeader(ctx, "Carried ashore"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < supplies.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(supplies.get(i));
        }
        content.addView(bodyText(ctx, sb.toString()));
    }

    private static void addSkills(Context ctx, LinearLayout content, Person p) {
        content.addView(CodexWidgets.sectionHeader(ctx, "Skills — learned only by doing"));
        if (p.ageYears == 0) {
            content.addView(bodyText(ctx, "Too young to have skills yet."));
            return;
        }
        LinearLayout card = CodexWidgets.entryCard(ctx);
        List<Types.Skill> order = new ArrayList<>(Arrays.asList(Types.Skill.values()));
        Collections.sort(order, new Comparator<Types.Skill>() {
            @Override public int compare(Types.Skill a, Types.Skill b) {
                return Double.compare(p.skill(b), p.skill(a));
            }
        });
        for (Types.Skill s : order) {
            double v = p.skill(s);
            String label = WikiUi.pretty(s.name());
            if (v <= 0 && p.skillAttempts[s.ordinal()] == 0) {
                // Unattempted: track only, no fill (a 0 bar would read as danger).
                card.addView(barRow(ctx, label, 0, CodexTheme.TEXT_MUTED));
            } else {
                card.addView(barRow(ctx, label, v, goodHighColor(v)));
            }
            if (p.skillAttempts[s.ordinal()] > 0) {
                card.addView(smallText(ctx, p.skillAttempts[s.ordinal()] + " attempts"));
            }
        }
        content.addView(card);
    }

    private static void addFamilyAndBlood(Sim sim, LinearLayout content, Person p) {
        Context ctx = content.getContext();
        content.addView(CodexWidgets.sectionHeader(ctx, "Family & blood"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        boolean anyLine = false;
        String inheritance = Genetics.describeInheritance(sim, p);
        if (inheritance != null && !inheritance.isEmpty()) {
            card.addView(bodyText(ctx, inheritance));
            anyLine = true;
        }
        if (sim.generations.lexicon.generation() > 0) {
            String fire = sim.generations.lexicon.wordFor(
                    sim.generations.lexicon.generation(), "fire");
            String sea = sim.generations.lexicon.wordFor(
                    sim.generations.lexicon.generation(), "sea");
            card.addView(bodyText(ctx, "They speak generation "
                    + (sim.generations.lexicon.generation() + 1)
                    + " island speech — fire is '" + fire + "', the sea is '" + sea + "'."));
            anyLine = true;
        }
        Person venerated = sim.generations.myth.mostVeneratedFounder(sim);
        if (venerated != null && venerated.id == p.id) {
            card.addView(bodyText(ctx, "The camp speaks of " + p.firstName
                    + " as if they had been larger than life."));
            anyLine = true;
        }
        if (!anyLine) {
            card.addView(bodyText(ctx, "Born before the island — no island family yet."));
        }
        content.addView(card);
    }

    private static void addOwnAndOwe(Sim sim, LinearLayout content, Person p) {
        Context ctx = content.getContext();
        content.addView(CodexWidgets.sectionHeader(ctx, "What they own & owe"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        List<String> owned = new ArrayList<>();
        for (Tool t : sim.island.tools) {
            if (t.ownerId != p.id) continue;
            String line = WikiUi.pretty(t.type.name());
            if (t.lentToId >= 0) {
                Person borrower = sim.getPerson(t.lentToId);
                line += " (lent to " + (borrower == null ? "someone" : borrower.firstName)
                        + " until day " + (t.lentUntilMinute / Sim.DAY_MINUTES + 1) + ")";
            }
            owned.add(line);
        }
        for (Structure s : sim.island.structures) {
            if (s.ownerId == p.id) {
                owned.add(WikiUi.pretty(s.type.name()) + " at "
                        + WikiUi.pretty(s.place.name()));
            }
        }
        if (owned.isEmpty()) {
            card.addView(bodyText(ctx, "Owns nothing yet — everything is shared."));
        } else {
            for (String line : owned) card.addView(bodyText(ctx, "• " + line));
        }
        for (Person other : sim.people) {
            if (other.id == p.id || !other.alive) continue;
            double d = sim.relationships.relationship(sim, p, other).debt;
            if (d >= 8) {
                card.addView(bodyText(ctx,
                        "Owes " + other.firstName + " " + (int) (d / 8) + " meal(s)."));
            }
            double owed = sim.relationships.relationship(sim, other, p).debt;
            if (owed >= 8) {
                card.addView(bodyText(ctx, other.firstName + " owes " + p.firstName
                        + " " + (int) (owed / 8) + " meal(s)."));
            }
        }
        content.addView(card);
    }

    private static void addRelationships(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Relationships"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        boolean anyRel = false;
        for (final Person other : sim.people) {
            if (other.id == p.id) continue;
            anyRel = true;
            LinearLayout row = horizontalRow(ctx);
            row.addView(nav.personLink(other));
            double aff = p.affinityTo(other.id);
            double tr = p.trustTo(other.id);
            TextView t = inlineText(ctx, " — affinity " + WikiUi.signed(aff)
                    + ", trust " + WikiUi.signed(tr)
                    + " (" + WikiUi.affinityWord(aff) + ")"
                    + (other.alive ? "" : " · died"));
            t.setTextColor(CodexTheme.TEXT_SECONDARY);
            row.addView(t);
            card.addView(row);
            // Bond bar (doc 5.9): warmth() from RelationshipStore is
            // -100..100; mapped to a 0-100 bond for the thin bar and
            // the number beside it.
            Relationship rel = sim.relationships.relationship(sim, p, other);
            int bond = (int) Math.round((rel.warmth() + CodexTheme.VITALS_MAX) / 2.0);
            bond = Math.max(0, Math.min(CodexTheme.VITALS_MAX, bond));
            card.addView(barRow(ctx, "Bond", bond, goodHighColor(bond)));
            // Last shared event (doc 5.9): verbatim memory / log text,
            // and nothing at all when neither exists — never invented.
            String shared = lastSharedEvent(sim, p, other);
            if (shared != null && !shared.isEmpty()) {
                card.addView(smallText(ctx, shared));
            }
        }
        if (!anyRel) card.addView(bodyText(ctx, "No one else on the island."));
        content.addView(card);
    }

    /**
     * Last shared event for a pair (doc 5.9 / gap §3.2): the newest
     * episodic memory in either person's list whose people[] names
     * the other person — Memory.people lists the OTHER people
     * involved, so the rememberer is never in their own list and
     * "both" is read across the two lists — else the newest log
     * entry whose text names both people. Verbatim text; null when
     * neither exists. The memory scan is the cheaper lookup, so it
     * runs first.
     */
    private static String lastSharedEvent(Sim sim, Person a, Person b) {
        Memory best = null;
        for (Memory m : a.mind.episodic) {
            if (m.people.contains(b.id)
                    && (best == null || m.minuteFormed > best.minuteFormed)) {
                best = m;
            }
        }
        for (Memory m : b.mind.episodic) {
            if (m.people.contains(a.id)
                    && (best == null || m.minuteFormed > best.minuteFormed)) {
                best = m;
            }
        }
        if (best != null && best.text != null && !best.text.isEmpty()) {
            return best.text;
        }
        List<EventLog.Entry> entries = new ArrayList<>(sim.log.entries());
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.text == null || e.text.isEmpty()) continue;
            if (e.text.contains(a.firstName) && e.text.contains(b.firstName)) {
                return e.text;
            }
        }
        return null;
    }

    private static void addMemories(Context ctx, LinearLayout content, Person p) {
        if (p.mind.memories.isEmpty()) return;
        content.addView(CodexWidgets.sectionHeader(ctx, "Memories"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (int i = p.mind.memories.size() - 1; i >= 0; i--) {
            card.addView(bodyText(ctx, "• " + p.mind.memories.get(i)));
        }
        content.addView(card);
    }

    // ------------------------------------------------------------------ timeline

    private static void addTimeline(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Their log"));
        List<EventLog.Entry> mine = new ArrayList<>();
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (e.personId == p.id) mine.add(e);
        }
        if (mine.isEmpty()) {
            content.addView(bodyText(ctx, "Nothing in the log about " + p.firstName + " yet."));
            return;
        }
        addLogRows(nav, sim, content, mine, LOG_CAP);
        content.addView(nav.link("See full log", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(CodexNav.PAGE_LOG, 0);
            }
        }));
    }

    /**
     * Log entries, newest first (copied from MainActivity.addLogRows):
     * time chip + journal text + type dot, person-name links, thought /
     * dream / moral lines in their own voice, event illustrations,
     * sleep-stint-hidden entries skipped, cap note.
     */
    private static void addLogRows(CodexNav nav, Sim sim, LinearLayout content,
            List<EventLog.Entry> entries, int cap) {
        Context ctx = nav.context();
        int shown = 0;
        for (int i = entries.size() - 1; i >= 0 && shown < cap; i--, shown++) {
            final EventLog.Entry e = entries.get(i);
            if (!Aliveness.isWakingEntryVisible(sim, e)) continue;
            Bitmap thumb = null;
            try {
                thumb = nav.eventImage(e);
            } catch (Exception ignored) {
                // A missing picture is simply skipped.
            }
            String timeChip = dayTimeChip(sim, e.minute);
            if (e.personId < 0) {
                content.addView(CodexWidgets.logLine(ctx, timeChip, e.text,
                        typeColorFor(e.category)));
            } else {
                final Person entryPerson = sim.getPerson(e.personId);
                if (entryPerson == null) {
                    content.addView(CodexWidgets.logLine(ctx, timeChip, e.text,
                            typeColorFor(e.category)));
                } else {
                    String journal = formatJournalEntry(entryPerson, e);
                    List<CodexWidgets.LogLink> links = new ArrayList<>();
                    links.add(new CodexWidgets.LogLink(entryPerson.firstName,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    nav.go(CodexNav.PAGE_PERSON, entryPerson.id);
                                }
                            }));
                    content.addView(CodexWidgets.logLine(ctx, timeChip, journal,
                            typeColorFor(e.category), links));
                }
            }
            // v1.8.10: the illustration belongs to THIS entry, so it
            // renders BELOW its own text. Above it, the picture read as
            // belonging to the entry above it (Pedro's screenshot: the
            // beach care picture under Maya's 11:25 injury entry looked
            // attached to the 12:38 thought below it).
            if (thumb != null) {
                ImageView iv = new ImageView(ctx);
                iv.setImageBitmap(thumb);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setAdjustViewBounds(true);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        CodexTheme.dp(ctx,
                                CodexTheme.SPACE_32 * 4 + CodexTheme.SPACE_12));
                lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
                iv.setLayoutParams(lp);
                content.addView(iv);
            }
        }
        if (entries.size() > cap) {
            content.addView(smallText(ctx, "Showing the newest " + cap + " of "
                    + entries.size() + " entries."));
        }
    }

    // ------------------------------------------------------- categories + actions

    /**
     * Categories footer (inventory row 155): the person's first name and
     * background. The old tap opened the search overlay with that term;
     * Category chips open the Search tab with the term prefilled.
     */
    private static void addCategoriesFooter(final CodexNav nav, LinearLayout content, Person p) {
        Context ctx = nav.context();
        content.addView(smallText(ctx, "Categories:"));
        LinearLayout row = horizontalRow(ctx);
        row.addView(CodexWidgets.chip(ctx, p.firstName, new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.searchFor(p.firstName);
            }
        }));
        if (p.background != null && !p.background.isEmpty()) {
            row.addView(CodexWidgets.chip(ctx, p.background, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.searchFor(p.background);
                }
            }));
        }
        content.addView(row);
    }

    /**
     * Actions (doc 5.3): Follow survivor (primary ember, state reflects
     * watched) and Pin entry (secondary). Follow uses the nav watch
     * store ("person:" + id). Pin uses a separate "pinned_keys" string
     * set in the SAME SharedPreferences file MainActivity.uiPrefs()
     * uses ("castaway-ui"), read directly so the pin survives without
     * going through the watch store.
     */
    private static void addActions(CodexNav nav, LinearLayout content, Person p) {
        Context ctx = nav.context();
        final String key = "person:" + p.id;
        final boolean watched = nav.isWatched(key);
        content.addView(CodexWidgets.primaryButton(ctx,
                watched ? "Following survivor" : "Follow survivor",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.setWatched(key, !nav.isWatched(key));
                        nav.refresh();
                    }
                }));
        content.addView(gap(ctx));
        // Compare (doc 5.8): opens the compare screen with this
        // person pre-selected. PAGE_COMPARE = 105 is added to
        // CodexNav by the shell chunk (K); the literal is used until
        // then.
        content.addView(CodexWidgets.secondaryButton(ctx, "Compare",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(105, p.id);
                    }
                }));
        content.addView(gap(ctx));
        SharedPreferences prefs = ctx.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> pinned = prefs.getStringSet(PINNED_KEYS, new HashSet<String>());
        final boolean isPinned = pinned != null && pinned.contains(key);
        content.addView(CodexWidgets.secondaryButton(ctx,
                isPinned ? "Pinned" : "Pin entry",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        SharedPreferences prefs = ctx.getSharedPreferences(
                                UI_PREFS_NAME, Context.MODE_PRIVATE);
                        Set<String> keys = new HashSet<>(
                                prefs.getStringSet(PINNED_KEYS, new HashSet<String>()));
                        if (keys.contains(key)) keys.remove(key);
                        else keys.add(key);
                        prefs.edit().putStringSet(PINNED_KEYS, keys).apply();
                        nav.refresh();
                    }
                }));
    }

    // ------------------------------------------------------------------ memorial

    /**
     * Memorial body for a dead / departed person (inventory rows
     * 156-161). The header above is shared with the living page; this
     * adds only the memorial body. Thoughts, dreams, reflections,
     * inner life, memories and log stay readable, as in the old page.
     */
    private static void addMemorialBody(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        Bitmap memorial = memorialImage(nav, sim, p);
        if (memorial != null) {
            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(memorial);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setAdjustViewBounds(true);
            // 220dp in the old page; token arithmetic lands on 216dp.
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    CodexTheme.dp(ctx, CodexTheme.SPACE_32 * 6 + CodexTheme.SPACE_24));
            lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
            iv.setLayoutParams(lp);
            content.addView(iv);
        }

        LinearLayout card = CodexWidgets.entryCard(ctx);
        if (p.departed) {
            card.addView(headingText(ctx,
                    "Sailed away on " + WikiUi.fmtSimMinute(sim, p.departedMinute)));
            card.addView(bodyText(ctx, "Fate unknown — no rescue, no return, no word since."));
            if (p.departNote != null && !p.departNote.isEmpty()) {
                String note = p.departNote.endsWith(".") ? p.departNote : p.departNote + ".";
                card.addView(bodyText(ctx, p.fullName() + " " + note));
            }
            card.addView(bodyText(ctx, "Arrived on the island on day 1, aged "
                    + p.ageYears + " · " + p.background + "."));
            content.addView(card);
            // No final readings or grave for the departed.
            addRememberedBy(nav, sim, content, p);
            addMemories(ctx, content, p);
            addThoughtsSection(nav, sim, content, p, "What they were thinking");
            addDreamsSection(nav, sim, content, p);
            addReflectionsSection(nav, sim, content, p);
            addInnerLifeSection(sim, content, p);
            addTimeline(nav, sim, content, p);
            return;
        }

        card.addView(headingText(ctx, "Died on " + WikiUi.fmtSimMinute(sim, p.deathMinute)));
        card.addView(bodyText(ctx, "Cause: "
                + WikiUi.pretty(p.deathCause == null ? "UNKNOWN" : p.deathCause.name()) + "."));
        if (p.deathNote != null && !p.deathNote.isEmpty()) {
            String note = p.deathNote.endsWith(".") ? p.deathNote : p.deathNote + ".";
            card.addView(bodyText(ctx, p.fullName() + " " + note));
        }
        card.addView(bodyText(ctx, "Arrived on the island on day 1, aged "
                + p.ageYears + " · " + p.background + "."));
        for (Decomposition.Grave g : sim.decomposition.graves) {
            if (g.personId == p.id) {
                card.addView(bodyText(ctx, Decomposition.graveDescription(sim, g)));
                break;
            }
        }
        String lastWords = sim.endsOfLife.lastWordsOf(sim, p);
        if (lastWords != null && !lastWords.isEmpty()) {
            card.addView(bodyText(ctx, lastWords));
        }
        content.addView(card);

        content.addView(CodexWidgets.sectionHeader(ctx, "Final readings"));
        Body b = p.body;
        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        rows.add(new CodexWidgets.InfoRow("Health",
                (int) b.overallHealth() + "% — " + p.worstConditionText()));
        rows.add(new CodexWidgets.InfoRow("Will to live", (int) p.mind.willToLive + " / 100"));
        rows.add(new CodexWidgets.InfoRow("Core temp", Units.temp(b.coreTempC)));
        rows.add(new CodexWidgets.InfoRow("Heart rate", (int) b.heartRate + " bpm"));
        content.addView(CodexWidgets.infobox(ctx, rows));

        addRememberedBy(nav, sim, content, p);
        addMemories(ctx, content, p);
        addThoughtsSection(nav, sim, content, p, "What they were thinking");
        addDreamsSection(nav, sim, content, p);
        addReflectionsSection(nav, sim, content, p);
        addInnerLifeSection(sim, content, p);
        addTimeline(nav, sim, content, p);
    }

    /** Memorial picture: the "Death / memorial" event image, resolved
     *  through the nav's event-image lookup on the person's death entry
     *  (falling back to the thing-image lookup). Null when unavailable. */
    private static Bitmap memorialImage(CodexNav nav, Sim sim, Person p) {
        try {
            for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
                if (EventLog.DEATH.equals(e.category) && e.personId == p.id) {
                    Bitmap b = nav.eventImage(e);
                    if (b != null) return b;
                    break;
                }
            }
        } catch (Exception ignored) {
            // No memorial picture: the page continues without one.
        }
        try {
            return nav.thingImage("Death / memorial");
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void addRememberedBy(CodexNav nav, Sim sim, LinearLayout content, Person p) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Remembered by"));
        List<Person> rememberers = new ArrayList<>();
        for (Person other : sim.people) {
            if (!other.alive || other.id == p.id) continue;
            for (String m : other.mind.memories) {
                if (m.contains(p.firstName)) {
                    rememberers.add(other);
                    break;
                }
            }
        }
        if (rememberers.isEmpty()) {
            content.addView(bodyText(ctx, "No one on the island carries a memory of "
                    + p.firstName + " yet."));
            return;
        }
        for (Person other : rememberers) {
            content.addView(nav.personLink(other));
        }
    }
}

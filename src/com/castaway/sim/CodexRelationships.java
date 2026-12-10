package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Faction;
import com.castaway.sim.engine.Memory;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Relationship;
import com.castaway.sim.engine.Sim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Relationships web (v1.8.11, Codex design doc 5.9, mockup 06).
 *
 * <p>Page kind {@link #PAGE_RELATIONSHIPS} = 106; the shell chunk wires it
 * into {@code CodexNav} / {@code MainActivity.renderCurrent}. Until then
 * this file is self-contained: the only entry point is
 * {@link #render(CodexNav, Sim, LinearLayout, int)}.
 *
 * <p>Bond is a DISPLAY summary only — there is no stored single bond
 * field in the engine (GAP 3.2). For an unordered pair {A, B}:
 * {@code bond = round((warmth(A->B) + warmth(B->A)) / 2)}, where each
 * directed warmth is {@link Relationship#warmth()} (display-only per its
 * own javadoc; no decision may use it, and this renderer makes none).
 * The web therefore never invents a number: every line, bar and "BOND N"
 * is the rounded mean of the two stored directed warmth values.
 *
 * <p>Layout is deterministic (no RNG): living people sorted by id, placed
 * on a circle; centred mode puts the centre person in the middle with
 * their connections around them. Read-only Sim access: the only store
 * call is {@code sim.relationships.relationship(sim, a, b)}, the engine's
 * own read accessor, which the survivor entry already uses
 * ({@code CodexSurvivor:1467}); its lazy {@code ensureSeeded} fills
 * missing pairs idempotently, exactly as any other UI read does.
 *
 * <p>"Last shared event" is derived, never invented: the newest
 * {@link Memory} in either person's {@code mind.episodic} whose
 * {@code people} contains the other id, else the newest
 * {@link EventLog} entry whose text mentions both first names. If
 * neither exists, nothing is shown under the bond line.
 *
 * <p>All colours, spacing, radii and fonts come from {@link CodexTheme};
 * no raw literals. Mockup names (Theo, Mara, Iris, Rafe, June) are
 * placeholders — this page renders the real cast only.
 */
public final class CodexRelationships {

    private CodexRelationships() {}

    /** Page kind for this screen (shell chunk adds it to CodexNav). */
    public static final int PAGE_RELATIONSHIPS = 106;

    /** Web canvas height (task: about 320dp, fixed, inside a scrollable page). */
    private static final int WEB_HEIGHT_DP = 320;
    /** Portrait node diameter. */
    private static final int NODE_DP = 48;
    /** |bond| below this is "near-zero": muted, thinnest line. */
    private static final int NEAR_ZERO_BOND = 10;
    /** Whole-web list: strongest pairs shown (by |bond|). */
    private static final int WHOLE_WEB_LIST_MAX = 12;

    /** Selected pair (unordered, stored low-id first), or -1 / -1. Static
     *  so the selection survives the shell's 10 s page rebuild, the same
     *  way CodexRoster keeps its collapsed groups. */
    private static int selectedA = -1;
    private static int selectedB = -1;

    // ------------------------------------------------------------ entry point

    /**
     * Renders the Relationships page into {@code content}.
     *
     * @param centerPersonId 0 for the whole web; &gt; 0 to centre on that
     *                       person (a deceased centre falls back to the
     *                       whole web — the dead are not web nodes).
     */
    public static void render(CodexNav nav, Sim sim, LinearLayout content,
            int centerPersonId) {
        Context ctx = nav.context();

        List<Person> living = livingPeople(sim);
        Person centre = null;
        if (centerPersonId > 0) {
            centre = personById(sim, centerPersonId);
            if (centre == null || !centre.alive) {
                centre = null; // deceased / unknown centre: whole web
            }
        }

        TextView title = new TextView(ctx);
        title.setText(centre == null ? "Relationships"
                : centre.firstName + " — Relationships");
        CodexTheme.setFace(title, CodexTheme.title(ctx));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(title);
        content.addView(smallText(ctx, centre == null
                ? living.size() + " alive · " + pairCount(living) + " pairs"
                : centre.fullName() + " · " + (living.size() - 1) + " living connections"));

        if (living.size() < 2) {
            content.addView(bodyText(ctx, living.isEmpty()
                    ? "No one is alive on the island."
                    : "No one else to relate to."));
            return;
        }

        // --- relationship web card (mockup 06) -------------------------
        LinearLayout webCard = CodexWidgets.entryCard(ctx);
        RelationshipWebView web = new RelationshipWebView(ctx, nav, sim, living, centre);
        web.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, WEB_HEIGHT_DP)));
        webCard.addView(web);
        webCard.addView(legendRow(ctx));
        content.addView(webCard);

        // --- detail card for the selected pair -------------------------
        Pair selected = selectedPair(sim, living, centre);
        if (selected != null) {
            content.addView(detailCard(nav, sim, selected));
        }

        // --- per-survivor / strongest-pairs list -----------------------
        content.addView(CodexWidgets.sectionHeader(ctx,
                centre == null ? "Strongest bonds" : "Bonds"));
        LinearLayout listCard = CodexWidgets.entryCard(ctx);
        List<Pair> rows = centre == null
                ? strongestPairs(sim, peopleSorted(sim), WHOLE_WEB_LIST_MAX)
                : bondsOf(sim, living, centre);
        boolean anyRow = false;
        for (Pair pair : rows) {
            listCard.addView(pairRow(nav, sim, pair, selected));
            anyRow = true;
        }
        if (!anyRow) {
            listCard.addView(bodyText(ctx, "No bonds to show."));
        }
        content.addView(listCard);
    }

    // ------------------------------------------------------------- data model

    /** One unordered living pair with its display bond. */
    private static final class Pair {
        final Person a;
        final Person b;
        /** Rounded mean of the two directed warmth() values, -100..100. */
        final int bond;

        Pair(Person a, Person b, int bond) {
            this.a = a;
            this.b = b;
            this.bond = bond;
        }
    }

    private static List<Person> livingPeople(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive) {
                out.add(p);
            }
        }
        Collections.sort(out, new Comparator<Person>() {
            @Override
            public int compare(Person x, Person y) {
                return Integer.compare(x.id, y.id);
            }
        });
        return out;
    }

    private static List<Person> peopleSorted(Sim sim) {
        List<Person> out = new ArrayList<>(sim.people);
        Collections.sort(out, new Comparator<Person>() {
            @Override
            public int compare(Person x, Person y) {
                return Integer.compare(x.id, y.id);
            }
        });
        return out;
    }

    private static Person personById(Sim sim, int id) {
        for (Person p : sim.people) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    private static int pairCount(List<Person> living) {
        int n = living.size();
        return n * (n - 1) / 2;
    }

    /** Display bond for an unordered pair: the rounded mean of the two
     *  directed warmth() values. Never a stored number — see class doc. */
    private static int bondBetween(Sim sim, Person a, Person b) {
        Relationship ab = sim.relationships.relationship(sim, a, b);
        Relationship ba = sim.relationships.relationship(sim, b, a);
        double mean = (ab.warmth() + ba.warmth()) / 2.0;
        if (mean > 100) {
            mean = 100;
        } else if (mean < -100) {
            mean = -100;
        }
        return (int) Math.round(mean);
    }

    private static List<Pair> allPairs(Sim sim, List<Person> living) {
        List<Pair> out = new ArrayList<>();
        for (int i = 0; i < living.size(); i++) {
            for (int j = i + 1; j < living.size(); j++) {
                Person a = living.get(i);
                Person b = living.get(j);
                out.add(new Pair(a, b, bondBetween(sim, a, b)));
            }
        }
        return out;
    }

    /** Whole-web list: all pairs by |bond| descending, strongest first.
     *  The caller passes every person (living + deceased) so deceased
     *  people appear here — dimmed, with their death day — even though
     *  they are never web nodes. */
    private static List<Pair> strongestPairs(Sim sim, List<Person> people, int max) {
        List<Pair> pairs = allPairs(sim, people);
        Collections.sort(pairs, new Comparator<Pair>() {
            @Override
            public int compare(Pair x, Pair y) {
                int byStrength = Integer.compare(Math.abs(y.bond), Math.abs(x.bond));
                if (byStrength != 0) {
                    return byStrength;
                }
                int byA = Integer.compare(x.a.id, y.a.id);
                return byA != 0 ? byA : Integer.compare(x.b.id, y.b.id);
            }
        });
        return pairs.size() > max ? pairs.subList(0, max) : pairs;
    }

    /** Centred list: the centre person's connections by bond descending
     *  (strongest first, doc 5.9). Includes deceased connections — they
     *  render dimmed with their death day (see {@link #pairRow}). */
    private static List<Pair> bondsOf(Sim sim, List<Person> living, Person centre) {
        List<Pair> out = new ArrayList<>();
        List<Person> others = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.id != centre.id) {
                others.add(p);
            }
        }
        Collections.sort(others, new Comparator<Person>() {
            @Override
            public int compare(Person x, Person y) {
                return Integer.compare(x.id, y.id);
            }
        });
        for (Person other : others) {
            out.add(new Pair(centre, other, bondBetween(sim, centre, other)));
        }
        Collections.sort(out, new Comparator<Pair>() {
            @Override
            public int compare(Pair x, Pair y) {
                int byBond = Integer.compare(y.bond, x.bond);
                if (byBond != 0) {
                    return byBond;
                }
                return Integer.compare(x.b.id, y.b.id);
            }
        });
        return out;
    }

    /** The currently selected pair, validated against the sim (both
     *  people must still exist); a pair with a deceased member stays
     *  selectable from the list even though it has no web line to
     *  highlight. Defaults to the strongest pair so the detail card is
     *  never empty (centred: the centre person's strongest LIVING
     *  connection). */
    private static Pair selectedPair(Sim sim, List<Person> living, Person centre) {
        if (selectedA >= 0 && selectedB >= 0) {
            Person a = personById(sim, selectedA);
            Person b = personById(sim, selectedB);
            if (a != null && b != null && a.id != b.id) {
                return new Pair(a, b, bondBetween(sim, a, b));
            }
            selectedA = -1;
            selectedB = -1;
        }
        List<Pair> candidates = centre == null
                ? strongestPairs(sim, living, 1)
                : bondsOf(sim, living, centre);
        for (Pair p : candidates) {
            if (p.a.alive && p.b.alive) {
                selectedA = Math.min(p.a.id, p.b.id);
                selectedB = Math.max(p.a.id, p.b.id);
                return p;
            }
        }
        return null;
    }

    /** Records a line tap: the detail card and the web highlight follow
     *  on the next render (the tap asks the shell to rebuild the page). */
    private static void selectPair(CodexNav nav, Pair pair) {
        selectedA = Math.min(pair.a.id, pair.b.id);
        selectedB = Math.max(pair.a.id, pair.b.id);
        nav.refresh();
    }

    // ------------------------------------------------------- last shared event

    /**
     * The last shared event for a pair, verbatim, or null when there is
     * none — never invented. First the newest shared episodic memory
     * (either person's {@code mind.episodic} whose {@code people} contains
     * the other id); failing that, the newest log entry whose text mentions
     * both first names.
     */
    private static String lastSharedEvent(Sim sim, Person a, Person b) {
        String best = null;
        long bestMinute = Long.MIN_VALUE;
        for (Person holder : new Person[]{a, b}) {
            Person other = holder == a ? b : a;
            if (holder.mind == null) {
                continue;
            }
            for (Memory m : holder.mind.episodic) {
                if (m == null || m.text == null || m.text.isEmpty()) {
                    continue;
                }
                if (!m.people.contains(other.id)) {
                    continue;
                }
                long minute = m.minuteFormed; // -1 = unknown, stamped within a day
                if (minute > bestMinute) {
                    bestMinute = minute;
                    best = m.text;
                }
            }
        }
        if (best != null) {
            return best;
        }
        // Fallback: newest log entry mentioning both first names.
        List<EventLog.Entry> entries = sim.log.entries();
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e == null || e.text == null) {
                continue;
            }
            String text = e.text;
            String lower = text.toLowerCase(Locale.ROOT);
            if (lower.contains(a.firstName.toLowerCase(Locale.ROOT))
                    && lower.contains(b.firstName.toLowerCase(Locale.ROOT))) {
                return text;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ text helpers
    // Same styling pattern as CodexSurvivor's local helpers: all faces,
    // sizes, colours and spacing are CodexTheme token references.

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

    private static TextView smallText(Context ctx, String text) {
        TextView tv = bodyText(ctx, text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TOOLTIP);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        return tv;
    }

    private static TextView journalText(Context ctx, String text) {
        TextView tv = bodyText(ctx, text);
        CodexTheme.setFace(tv, CodexTheme.journal(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_JOURNAL);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        return tv;
    }

    private static TextView dataText(Context ctx, String text, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text == null ? "" : text);
        CodexTheme.setFace(tv, CodexTheme.data(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        tv.setTextColor(color);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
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

    private static GradientDrawable roundedDrawable(Context ctx, int fill,
            int strokeColor, int strokeWidthDp, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(CodexTheme.dp(ctx, radiusDp));
        if (strokeWidthDp > 0) {
            d.setStroke(CodexTheme.dp(ctx, strokeWidthDp), strokeColor);
        }
        return d;
    }

    /** Thin bond bar: |bond| of 100, ember for trust, rose for conflict,
     *  muted for near-zero. A plain track + weighted fill (no
     *  {@code CodexWidgets.vitalsBar} — that forces the danger colour
     *  under 25, which would misread a weak trust bond as danger). */
    private static View bondBar(Context ctx, int bond) {
        int strength = Math.abs(bond);
        int fillColor = strength < NEAR_ZERO_BOND
                ? CodexTheme.TEXT_MUTED
                : (bond >= 0 ? CodexTheme.ACCENT_EMBER : CodexTheme.STATUS_CRITICAL);
        LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(roundedDrawable(ctx, CodexTheme.BG_CHIP,
                0, 0, CodexTheme.RADIUS_PILL));
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.VITALS_BAR_HEIGHT));
        trackParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        track.setLayoutParams(trackParams);
        View fill = new View(ctx);
        fill.setBackground(roundedDrawable(ctx, fillColor,
                0, 0, CodexTheme.RADIUS_PILL));
        fill.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(strength, 1)));
        track.addView(fill);
        if (strength < CodexTheme.VITALS_MAX) {
            View rest = new View(ctx);
            rest.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT,
                    CodexTheme.VITALS_MAX - Math.max(strength, 1)));
            track.addView(rest);
        }
        return track;
    }

    /** "FIRSTA ↔ FIRSTB · BOND N" — first names caps, as the mockup does. */
    private static String bondLine(Person a, Person b, int bond) {
        return a.firstName.toUpperCase(Locale.ROOT) + " \u2194 "
                + b.firstName.toUpperCase(Locale.ROOT)
                + " \u00B7 BOND " + bond;
    }

    /** "Died D<N>" for a deceased person (roster's day formula). */
    private static String diedLabel(Person p) {
        return "Died D" + (p.deathMinute / Sim.DAY_MINUTES + 1);
    }

    // -------------------------------------------------------------- components

    /** Legend under the web (mockup 06): solid = Trust, dashed = Conflict,
     *  "Thicker = stronger". Drawn as text with line samples — no new prose
     *  beyond the mockup's own words. */
    private static View legendRow(Context ctx) {
        LinearLayout row = horizontalRow(ctx);
        row.setPadding(0, CodexTheme.dp(ctx, CodexTheme.SPACE_8), 0, 0);
        TextView trust = dataText(ctx, "\u2014 Trust", CodexTheme.TEXT_SECONDARY);
        TextView conflict = dataText(ctx, "  - - Conflict", CodexTheme.TEXT_SECONDARY);
        TextView thicker = dataText(ctx, "  Thicker = stronger", CodexTheme.TEXT_SECONDARY);
        row.addView(trust);
        row.addView(conflict);
        row.addView(thicker);
        return row;
    }

    /** Detail card for one pair: the bond line plus the last shared event
     *  verbatim — or nothing under the bond line when there is none. */
    private static LinearLayout detailCard(CodexNav nav, Sim sim, final Pair pair) {
        Context ctx = nav.context();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        int bondColor = Math.abs(pair.bond) < NEAR_ZERO_BOND
                ? CodexTheme.TEXT_SECONDARY
                : (pair.bond >= 0 ? CodexTheme.ACCENT_EMBER : CodexTheme.STATUS_CRITICAL);
        card.addView(dataText(ctx, bondLine(pair.a, pair.b, pair.bond), bondColor));
        // v2.0 Phase 2b — visible reconciliation: resentment still carried,
        // and the work of repairing it. The bond bar shows the warmth;
        // these lines show what it cost to get there.
        Relationship ab = sim.relationships.relationship(sim, pair.a, pair.b);
        Relationship ba = sim.relationships.relationship(sim, pair.b, pair.a);
        int resAb = (int) Math.round(ab.resentment);
        int resBa = (int) Math.round(ba.resentment);
        if (resAb > 0 || resBa > 0) {
            StringBuilder res = new StringBuilder("Resentment: ");
            res.append(pair.a.firstName).append(" → ").append(pair.b.firstName).append(" ").append(resAb);
            res.append(", ").append(pair.b.firstName).append(" → ").append(pair.a.firstName).append(" ").append(resBa).append(".");
            card.addView(smallText(ctx, res.toString()));
        }
        String repair = sim.relationships.repairLine(sim, pair.a, pair.b);
        if (!repair.isEmpty()) {
            card.addView(smallText(ctx, repair));
        }
        String event = lastSharedEvent(sim, pair.a, pair.b);
        if (event != null) {
            card.addView(journalText(ctx, event));
        }
        return card;
    }

    /** One list row: both names + bond number, the bond bar, and the
     *  last-shared-event line (verbatim, or nothing). Deceased people
     *  render dimmed with their death day; they appear here only, never
     *  as web nodes. Tapping a row selects the pair (same as tapping its
     *  line on the web). */
    private static View pairRow(final CodexNav nav, final Sim sim,
            final Pair pair, Pair selected) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        row.setLayoutParams(lp);

        boolean deceased = !pair.a.alive || !pair.b.alive;
        if (deceased) {
            row.setAlpha(CodexTheme.DIMMED_ALPHA);
        }

        LinearLayout head = horizontalRow(ctx);
        TextView names = bodyText(ctx, pair.a.firstName + " \u2194 " + pair.b.firstName
                + (pair.a.alive ? "" : " \u00B7 " + diedLabel(pair.a))
                + (pair.b.alive ? "" : " \u00B7 " + diedLabel(pair.b)));
        names.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(names);
        int bondColor = Math.abs(pair.bond) < NEAR_ZERO_BOND
                ? CodexTheme.TEXT_SECONDARY
                : (pair.bond >= 0 ? CodexTheme.ACCENT_EMBER : CodexTheme.STATUS_CRITICAL);
        head.addView(dataText(ctx, "BOND " + pair.bond, bondColor));
        row.addView(head);
        row.addView(bondBar(ctx, pair.bond));
        String event = lastSharedEvent(sim, pair.a, pair.b);
        if (event != null) {
            TextView eventView = journalText(ctx, event);
            eventView.setTextColor(CodexTheme.TEXT_SECONDARY);
            row.addView(eventView);
        }

        boolean isSelected = selected != null
                && ((selected.a.id == pair.a.id && selected.b.id == pair.b.id)
                || (selected.a.id == pair.b.id && selected.b.id == pair.a.id));
        if (isSelected) {
            row.setBackground(roundedDrawable(ctx, CodexTheme.ACCENT_EMBER_SOFT,
                    0, 0, CodexTheme.RADIUS_CARD));
            int pad = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            row.setPadding(pad, pad, pad, pad);
        }
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectPair(nav, pair);
            }
        });
        return row;
    }

    // --------------------------------------------------------------- web view

    /** The relationship web: faction shaded areas, bond lines, portrait
     *  nodes. Tap (not drag) near a node navigates to that survivor;
     *  tap near a line selects the pair. */
    private static final class RelationshipWebView extends View {

        private final CodexNav nav;
        private final Sim sim;
        private final List<Person> living;
        private final Person centre;
        private final List<Pair> pairs;
        private final List<Bitmap> portraits;
        private final Map<Integer, float[]> nodeXY = new HashMap<>();
        private final float touchSlop;
        private float downX;
        private float downY;
        private boolean downValid;

        RelationshipWebView(Context ctx, CodexNav nav, Sim sim,
                List<Person> living, Person centre) {
            super(ctx);
            this.nav = nav;
            this.sim = sim;
            this.living = living;
            this.centre = centre;
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            // Centred: only the centre person's lines; whole web: every pair.
            List<Pair> all = allPairs(sim, living);
            if (centre == null) {
                this.pairs = all;
            } else {
                List<Pair> mine = new ArrayList<>();
                for (Pair p : all) {
                    if (p.a.id == centre.id || p.b.id == centre.id) {
                        mine.add(p);
                    }
                }
                this.pairs = mine;
            }
            this.portraits = new ArrayList<>();
            for (Person p : living) {
                portraits.add(nav.portraitFor(p.fullName()));
            }
            setContentDescription("Relationship web, " + living.size() + " people");
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            layoutNodes(w, h);
        }

        /** Deterministic layout: people in id order on a circle; the
         *  centre person (when set) sits in the middle. No RNG. */
        private void layoutNodes(int w, int h) {
            nodeXY.clear();
            if (w <= 0 || h <= 0) {
                return;
            }
            float nodeR = CodexTheme.dp(getContext(), NODE_DP) / 2f;
            float cx = w / 2f;
            float cy = h / 2f - CodexTheme.dp(getContext(), CodexTheme.SPACE_8);
            float radius = Math.min(w, h) / 2f - nodeR
                    - CodexTheme.dp(getContext(), CodexTheme.SPACE_24);
            if (radius < nodeR) {
                radius = nodeR;
            }
            List<Person> ring = new ArrayList<>();
            for (Person p : living) {
                if (centre != null && p.id == centre.id) {
                    nodeXY.put(p.id, new float[]{cx, cy});
                } else {
                    ring.add(p);
                }
            }
            int n = ring.size();
            for (int i = 0; i < n; i++) {
                double angle = -Math.PI / 2 + 2 * Math.PI * i / n;
                float x = (float) (cx + radius * Math.cos(angle));
                float y = (float) (cy + radius * Math.sin(angle));
                nodeXY.put(ring.get(i).id, new float[]{x, y});
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (nodeXY.isEmpty()) {
                layoutNodes(getWidth(), getHeight());
            }
            drawFactions(canvas);
            drawLines(canvas);
            drawNodes(canvas);
        }

        /** Soft rounded-rect backdrop behind each faction's members
         *  (reserve colour at low alpha) + the faction name as a label.
         *  Factions with fewer than two living members on the web, and
         *  inactive / merged factions, get no area. */
        private void drawFactions(Canvas canvas) {
            Context ctx = getContext();
            float nodeR = CodexTheme.dp(ctx, NODE_DP) / 2f;
            float pad = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
            for (Faction f : sim.factions) {
                if (f == null || !f.active || f.mergedIntoId >= 0) {
                    continue;
                }
                float minX = Float.MAX_VALUE;
                float minY = Float.MAX_VALUE;
                float maxX = Float.MIN_VALUE;
                float maxY = Float.MIN_VALUE;
                int membersOnWeb = 0;
                for (int memberId : f.memberIds) {
                    float[] xy = nodeXY.get(memberId);
                    if (xy == null) {
                        continue;
                    }
                    membersOnWeb++;
                    minX = Math.min(minX, xy[0]);
                    minY = Math.min(minY, xy[1]);
                    maxX = Math.max(maxX, xy[0]);
                    maxY = Math.max(maxY, xy[1]);
                }
                if (membersOnWeb < 2) {
                    continue;
                }
                int color = CodexTheme.RESERVE_PALETTE[
                        Math.abs(f.id) % CodexTheme.RESERVE_PALETTE.length];
                Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                // 15%-tint faction backdrop: the theme's own helper
                // (chipTintBackground does the argb math in CodexTheme,
                // the token source — no Color.* call here).
                fill.setColor(CodexTheme.chipTintBackground(color));
                RectF rect = new RectF(minX - nodeR - pad, minY - nodeR - pad,
                        maxX + nodeR + pad, maxY + nodeR + pad);
                float radius = CodexTheme.dp(ctx, CodexTheme.RADIUS_CARD);
                canvas.drawRoundRect(rect, radius, radius, fill);
                Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
                label.setTypeface(CodexTheme.data(ctx));
                label.setTextSize(CodexTheme.sp(ctx, CodexTheme.TEXT_DATA));
                label.setColor(color);
                String name = f.name == null ? "" : f.name.toUpperCase(Locale.ROOT);
                canvas.drawText(name, rect.left + CodexTheme.dp(ctx, CodexTheme.SPACE_8),
                        rect.top + CodexTheme.dp(ctx, CodexTheme.SPACE_16), label);
            }
        }

        /** Bond lines: thickness = strength, solid for trust (bond &gt;= 0),
         *  dashed for conflict (bond &lt; 0); ember / rose / muted. The
         *  selected pair draws thicker. */
        private void drawLines(Canvas canvas) {
            Context ctx = getContext();
            float density = ctx.getResources().getDisplayMetrics().density;
            for (Pair p : pairs) {
                float[] a = nodeXY.get(p.a.id);
                float[] b = nodeXY.get(p.b.id);
                if (a == null || b == null) {
                    continue;
                }
                boolean isSelected = selectedA == Math.min(p.a.id, p.b.id)
                        && selectedB == Math.max(p.a.id, p.b.id);
                float widthDp = 1f + (Math.abs(p.bond) / 100f) * 4f
                        + (isSelected ? 2f : 0f);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setStrokeWidth(widthDp * density);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                int color = Math.abs(p.bond) < NEAR_ZERO_BOND
                        ? CodexTheme.TEXT_MUTED
                        : (p.bond >= 0 ? CodexTheme.ACCENT_EMBER
                                : CodexTheme.STATUS_CRITICAL);
                paint.setColor(color);
                if (p.bond < 0) {
                    float dash = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
                    paint.setPathEffect(new DashPathEffect(
                            new float[]{dash, dash}, 0f));
                }
                canvas.drawLine(a[0], a[1], b[0], b[1], paint);
            }
        }

        /** Portrait nodes (bitmap when the picture library has one, else
         *  an initial circle) with the first name underneath. The centre
         *  person gets an ember ring; everyone else a hairline ring. */
        private void drawNodes(Canvas canvas) {
            Context ctx = getContext();
            float nodeR = CodexTheme.dp(ctx, NODE_DP) / 2f;
            float density = ctx.getResources().getDisplayMetrics().density;
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setStyle(Paint.Style.STROKE);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(CodexTheme.BG_RAISED);
            Paint initial = new Paint(Paint.ANTI_ALIAS_FLAG);
            initial.setTypeface(CodexTheme.data(ctx));
            initial.setTextSize(CodexTheme.sp(ctx, CodexTheme.TEXT_HEADING));
            initial.setColor(CodexTheme.TEXT_PRIMARY);
            initial.setTextAlign(Paint.Align.CENTER);
            Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
            name.setTypeface(CodexTheme.body(ctx));
            name.setTextSize(CodexTheme.sp(ctx, CodexTheme.TEXT_TOOLTIP));
            name.setColor(CodexTheme.TEXT_SECONDARY);
            name.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < living.size(); i++) {
                Person p = living.get(i);
                float[] xy = nodeXY.get(p.id);
                if (xy == null) {
                    continue;
                }
                float x = xy[0];
                float y = xy[1];
                Bitmap bitmap = portraits.get(i);
                if (bitmap != null) {
                    Path clip = new Path();
                    clip.addCircle(x, y, nodeR, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(clip);
                    RectF dest = new RectF(x - nodeR, y - nodeR, x + nodeR, y + nodeR);
                    canvas.drawBitmap(bitmap, null, dest, null);
                    canvas.restore();
                } else {
                    canvas.drawCircle(x, y, nodeR, fill);
                    String letter = p.firstName == null || p.firstName.isEmpty()
                            ? "?" : p.firstName.substring(0, 1).toUpperCase(Locale.ROOT);
                    canvas.drawText(letter, x,
                            y - (initial.descent() + initial.ascent()) / 2f, initial);
                }
                boolean isCentre = centre != null && p.id == centre.id;
                ring.setColor(isCentre
                        ? CodexTheme.ACCENT_EMBER : CodexTheme.LINE_HAIRLINE);
                ring.setStrokeWidth((isCentre
                        ? CodexTheme.STROKE_2 : CodexTheme.STROKE_1) * density);
                canvas.drawCircle(x, y, nodeR, ring);
                canvas.drawText(p.firstName, x,
                        y + nodeR + CodexTheme.dp(ctx, CodexTheme.SPACE_16), name);
            }
        }

        // ------------------------------------------------------- hit-testing
        // Tap only: a press that moves past the touch slop is a drag and
        // selects nothing. Nearest node wins over nearest line.

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    downValid = true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (downValid && (Math.abs(event.getX() - downX) > touchSlop
                            || Math.abs(event.getY() - downY) > touchSlop)) {
                        downValid = false;
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (downValid) {
                        handleTap(event.getX(), event.getY());
                    }
                    downValid = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    downValid = false;
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void handleTap(float x, float y) {
            Context ctx = getContext();
            float nodeR = CodexTheme.dp(ctx, NODE_DP) / 2f;
            // Nearest node first.
            Person nearestNode = null;
            float nearestNodeDist = Float.MAX_VALUE;
            for (Person p : living) {
                float[] xy = nodeXY.get(p.id);
                if (xy == null) {
                    continue;
                }
                float d = (float) Math.hypot(x - xy[0], y - xy[1]);
                if (d < nearestNodeDist) {
                    nearestNodeDist = d;
                    nearestNode = p;
                }
            }
            if (nearestNode != null
                    && nearestNodeDist <= nodeR + CodexTheme.dp(ctx, CodexTheme.SPACE_8)) {
                nav.go(CodexNav.PAGE_PERSON, nearestNode.id);
                return;
            }
            // Nearest line (point-to-segment distance).
            Pair nearestLine = null;
            float nearestLineDist = Float.MAX_VALUE;
            for (Pair p : pairs) {
                float[] a = nodeXY.get(p.a.id);
                float[] b = nodeXY.get(p.b.id);
                if (a == null || b == null) {
                    continue;
                }
                float d = distanceToSegment(x, y, a[0], a[1], b[0], b[1]);
                if (d < nearestLineDist) {
                    nearestLineDist = d;
                    nearestLine = p;
                }
            }
            float lineHit = Math.max(CodexTheme.dp(ctx, CodexTheme.SPACE_12),
                    (1f + Math.abs(nearestLine == null ? 0 : nearestLine.bond) / 100f * 4f)
                            * ctx.getResources().getDisplayMetrics().density / 2f
                            + CodexTheme.dp(ctx, CodexTheme.SPACE_8));
            if (nearestLine != null && nearestLineDist <= lineHit) {
                selectPair(nav, nearestLine);
            }
        }

        private static float distanceToSegment(float px, float py,
                float x1, float y1, float x2, float y2) {
            float dx = x2 - x1;
            float dy = y2 - y1;
            float lenSq = dx * dx + dy * dy;
            float t = lenSq == 0 ? 0
                    : ((px - x1) * dx + (py - y1) * dy) / lenSq;
            t = Math.max(0f, Math.min(1f, t));
            float cx = x1 + t * dx;
            float cy = y1 + t * dy;
            return (float) Math.hypot(px - cx, py - cy);
        }
    }
}

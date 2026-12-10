package com.castaway.sim;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Civilization;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compare screen (CODEX-DESIGN.md 5.8; mockup 05). NEW in v1.8.11.
 *
 * <p>Pick 2 (up to 4) survivors and see them side by side: status,
 * vitals, role, days survived and top skill, one attribute per row,
 * with the better value in {@code text.primary} and the other in
 * {@code text.muted} (via {@link CodexWidgets#compareTable}). Only
 * survivors are comparable in v1.8.11 — they are the only type with
 * full comparable data. Mockup names (Mara, Theo) and roles (Scout)
 * are placeholders; everything here is live sim data for the real
 * cast, and the role is the same derivation {@code CodexSurvivor}
 * uses (named Civilization specialist, else top skill through
 * {@code Civilization.titleFor} — so there is no Scout, Medic is
 * "Healer", Leader is "the speaker").
 *
 * <p>Selection is per-render static state, the same pattern as
 * {@code CodexRoster}'s sort/filter: it survives the 10 s rebuild.
 * {@code preselectedId} is the person id passed via
 * {@code nav.go(105, id)} (the survivor entry's "Compare" button);
 * a newly arrived preselected id resets the selection to just that
 * person, a repeat of the same id (e.g. the 10 s re-render) keeps
 * the user's current selection, and 0 keeps it too.
 *
 * <p>Header taps: {@code compareTable} takes no listeners, so the
 * column header is a separate tappable row of names inserted as the
 * first child of the table's own entry card, above a hairline. It
 * shares the card's padding and the table's weight-1 columns, so the
 * names line up with the columns exactly (see the alignment note on
 * {@link #render}).
 *
 * <p>Horizontal scroll: {@code compareTable} lays its cells out with
 * weight 1, and weighted cells collapse to zero width inside a
 * {@code HorizontalScrollView} (UNSPECIFIED measure), so the table
 * is given a fixed width — one {@link #COLUMN_WIDTH_DP} column for
 * the label plus one per selected person — and wrapped in a
 * {@code HorizontalScrollView}. On a phone that shows the label plus
 * 2 columns at once; a 3rd/4th column is reached by swiping.
 *
 * <p>Read-only: no sim state is mutated, no RNG is consumed. The
 * only sentence this screen writes is the pick instruction below;
 * every other string is a label, a name, or a live number.
 */
public final class CodexCompare {

    /** Page kind for this screen (chunk K adds it to {@code CodexNav}). */
    public static final int PAGE_COMPARE = 105;

    private static final int MAX_COMPARE = 4;
    private static final int MIN_COMPARE = 1;

    /** One table column, in dp, built from the card-padding token
     *  (7 x 16dp = 112dp): wide enough for "Fire-keeper" / "Climbing
     *  42" in mono 13sp and for the longest row label ("Days
     *  survived") in body 16sp, narrow enough that label + 2 columns
     *  fit a phone at once. */
    private static final int COLUMN_WIDTH_DP = CodexTheme.CARD_PADDING * 7;

    /** The one allowed new sentence (an instruction line, not log prose). */
    private static final String PICK_LINE = "Pick at least 2 survivors to compare.";

    /** Selected person ids, in selection order. Survives re-renders. */
    private static final List<Integer> selectedIds = new ArrayList<>();

    /** The preselected id the selection was last (re)seeded from. */
    private static int lastPreselectedId = 0;

    private CodexCompare() {
    }

    /**
     * Renders the Compare screen into {@code content}.
     *
     * <p>Header-tap alignment: EXACT by construction. The header row
     * is inserted into the same entry card {@code compareTable}
     * returns, so it shares the card's 16dp padding and total width;
     * its cells use the same weight-1 layout as the table's label and
     * value cells, with the same column count, so each name sits
     * directly above its column. The only difference is type: names
     * are body 16sp in ember (they are links), values are mono 13sp.
     */
    public static void render(CodexNav nav, Sim sim, LinearLayout content,
            int preselectedId) {
        Context ctx = nav.context();

        TextView title = new TextView(ctx);
        title.setText("Compare");
        CodexTheme.setFace(title, CodexTheme.title(ctx));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(title);

        seedSelection(sim, preselectedId);
        pruneSelection(sim);

        content.addView(pickRow(nav, sim));

        List<Person> selected = selectedPeople(sim);
        if (selected.size() < 2) {
            TextView line = new TextView(ctx);
            line.setText(PICK_LINE);
            CodexTheme.setFace(line, CodexTheme.body(ctx));
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            line.setTextColor(CodexTheme.TEXT_SECONDARY);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            line.setLayoutParams(lp);
            content.addView(line);
            return;
        }

        LinearLayout table = buildTable(ctx, sim, selected);
        table.addView(headerRow(nav, selected), 0);
        table.addView(hairline(ctx), 1);

        // Fixed width: weighted cells collapse inside a scroll view
        // (see the class javadoc), so the table is sized explicitly.
        LinearLayout.LayoutParams tableLp = new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, COLUMN_WIDTH_DP * (1 + selected.size())),
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tableLp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.CARD_GAP);
        table.setLayoutParams(tableLp);

        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(table);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(scroll);
    }

    // ------------------------------------------------------------- selection

    /** (Re)seed the selection from a newly arrived preselected id. */
    private static void seedSelection(Sim sim, int preselectedId) {
        if (preselectedId == 0 || preselectedId == lastPreselectedId) {
            return;
        }
        lastPreselectedId = preselectedId;
        selectedIds.clear();
        Person p = personById(sim, preselectedId);
        if (p != null && isLiving(p)) {
            selectedIds.add(p.id);
        }
    }

    /** Drop ids that no longer refer to a living person (died, sailed,
     *  or left the sim since the last render). */
    private static void pruneSelection(Sim sim) {
        for (int i = selectedIds.size() - 1; i >= 0; i--) {
            Person p = personById(sim, selectedIds.get(i));
            if (p == null || !isLiving(p)) {
                selectedIds.remove(i);
            }
        }
    }

    private static boolean isLiving(Person p) {
        return p.alive && !p.departed;
    }

    private static Person personById(Sim sim, int id) {
        for (Person p : sim.people) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    private static List<Person> selectedPeople(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (int id : selectedIds) {
            Person p = personById(sim, id);
            if (p != null && isLiving(p)) {
                out.add(p);
            }
        }
        return out;
    }

    /** Horizontal chip row of all people (first names), in
     *  {@code sim.people} order. Living chips toggle selection
     *  (max 4, min 1); deceased / departed chips are dimmed and have
     *  no tap action. Selected chips read ember, as in the roster's
     *  filter row. */
    private static HorizontalScrollView pickRow(final CodexNav nav, final Sim sim) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (final Person p : sim.people) {
            if (isLiving(p)) {
                final boolean isSelected = selectedIds.contains(p.id);
                TextView chipView = CodexWidgets.chip(ctx, p.firstName,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                if (selectedIds.contains(p.id)) {
                                    if (selectedIds.size() > MIN_COMPARE) {
                                        selectedIds.remove(Integer.valueOf(p.id));
                                    }
                                } else if (selectedIds.size() < MAX_COMPARE) {
                                    selectedIds.add(p.id);
                                }
                                nav.refresh();
                            }
                        });
                if (isSelected) {
                    chipView.setTextColor(CodexTheme.ACCENT_EMBER);
                }
                row.addView(withChipMargins(ctx, chipView));
            } else {
                TextView chipView = CodexWidgets.chip(ctx, p.firstName);
                chipView.setAlpha(CodexTheme.DIMMED_ALPHA);
                row.addView(withChipMargins(ctx, chipView));
            }
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(row);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private static TextView withChipMargins(Context ctx, TextView chipView) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        chipView.setLayoutParams(lp);
        return chipView;
    }

    // ----------------------------------------------------------------- table

    /** The tappable column-header row: an empty label cell (same
     *  weight as the table's labels) plus one ember name per selected
     *  person (same weight as the table's value cells). Tapping a
     *  name opens that survivor's entry. */
    private static LinearLayout headerRow(final CodexNav nav, List<Person> selected) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView labelCell = new TextView(ctx);
        labelCell.setText("");
        labelCell.setLayoutParams(weighted());
        row.addView(labelCell);

        for (final Person p : selected) {
            TextView name = new TextView(ctx);
            name.setText(p.firstName);
            CodexTheme.setFace(name, CodexTheme.body(ctx));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            name.setTextColor(CodexTheme.ACCENT_EMBER);
            name.setClickable(true);
            name.setFocusable(true);
            name.setMinHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setLayoutParams(weighted());
            name.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.go(CodexNav.PAGE_PERSON, p.id);
                }
            });
            row.addView(name);
        }
        return row;
    }

    /** Builds the 9-row table via {@code compareTable}. Rows, in
     *  order: Status, Health, Water, Food, Energy, Morale, Role,
     *  Days survived, Top skill. Columns are the selected people in
     *  selection order. */
    private static LinearLayout buildTable(Context ctx, Sim sim, List<Person> selected) {
        int cols = selected.size();
        String[] labels = {
                "Status", "Health", "Water", "Food", "Energy", "Morale",
                "Role", "Days survived", "Top skill"
        };
        String[][] values = new String[labels.length][cols];
        boolean[][] better = new boolean[labels.length][cols];

        int[] health = new int[cols];
        int[] water = new int[cols];
        int[] food = new int[cols];
        int[] energy = new int[cols];
        int[] morale = new int[cols];
        int[] days = new int[cols];
        int[] topLevel = new int[cols];
        int[] statusRank = new int[cols];
        boolean anyInactive = false;
        for (int c = 0; c < cols; c++) {
            Person p = selected.get(c);
            CodexWidgets.Status status = CodexWidgets.statusFor(ctx, sim, p);
            statusRank[c] = statusRank(status);
            if (status == CodexWidgets.Status.INACTIVE) {
                anyInactive = true;
            }
            health[c] = (int) p.body.overallHealth();
            water[c] = (int) p.body.hydration;
            food[c] = (int) p.body.hunger;
            energy[c] = (int) p.body.energy;
            morale[c] = (int) p.mind.morale;
            days[c] = daysSurvived(sim, p);
            topLevel[c] = topSkillLevel(p);
        }

        for (int c = 0; c < cols; c++) {
            Person p = selected.get(c);
            values[0][c] = statusWord(CodexWidgets.statusFor(ctx, sim, p));
            values[1][c] = health[c] + "%";
            values[2][c] = String.valueOf(water[c]);
            values[3][c] = String.valueOf(food[c]);
            values[4][c] = String.valueOf(energy[c]);
            values[5][c] = String.valueOf(morale[c]);
            String role = roleFor(sim, p);
            values[6][c] = role == null ? "—" : role;
            values[7][c] = String.valueOf(days[c]);
            values[8][c] = topSkillText(p);
        }

        // "Better": higher is better for Health / Water / Food /
        // Energy / Morale / Days survived / Top skill level; ties at
        // the best value all count as better. Status better is
        // Good > Watch > Critical; Inactive is not comparable, so
        // when any selected person is Inactive no Status cell is
        // marked better. Role has no better (all false).
        markBetterMax(better[1], health);
        markBetterMax(better[2], water);
        markBetterMax(better[3], food);
        markBetterMax(better[4], energy);
        markBetterMax(better[5], morale);
        markBetterMax(better[7], days);
        if (!anyInactive) {
            markBetterMax(better[0], statusRank);
        }
        int bestLevel = 0;
        for (int v : topLevel) {
            bestLevel = Math.max(bestLevel, v);
        }
        if (bestLevel > 0) {
            for (int c = 0; c < cols; c++) {
                better[8][c] = topLevel[c] == bestLevel;
            }
        }

        return CodexWidgets.compareTable(ctx, labels, values, better);
    }

    /** Marks every cell holding the row maximum as better. */
    private static void markBetterMax(boolean[] betterRow, int[] rowValues) {
        int best = Integer.MIN_VALUE;
        for (int v : rowValues) {
            best = Math.max(best, v);
        }
        for (int c = 0; c < rowValues.length; c++) {
            betterRow[c] = rowValues[c] == best;
        }
    }

    /** Good > Watch > Critical; Inactive ranks lowest and is handled
     *  by the any-Inactive rule in {@link #buildTable}, not here. */
    private static int statusRank(CodexWidgets.Status s) {
        switch (s) {
            case GOOD:
                return 3;
            case WATCH:
                return 2;
            case CRITICAL:
                return 1;
            case INACTIVE:
            default:
                return 0;
        }
    }

    /** The doc 4.2 word for a status (the word is always shown beside
     *  the colour, never colour alone). */
    private static String statusWord(CodexWidgets.Status s) {
        switch (s) {
            case WATCH:
                return "Watch";
            case CRITICAL:
                return "Critical";
            case INACTIVE:
                return "Inactive";
            case GOOD:
            default:
                return "Good";
        }
    }

    /** Days survived: founders arrived on day 1, so their count is
     *  the current sim day; island-born babies count from ageDays.
     *  Same derivation as the survivor entry's "Day N survived" chip. */
    private static int daysSurvived(Sim sim, Person p) {
        return p.ageYears == 0 ? p.ageDays + 1 : sim.dayNumber() + 1;
    }

    /**
     * Role, derived, never stored — the same derivation as
     * {@code CodexSurvivor.roleFor}: the camp's named specialist
     * title when Civilization has named one, else the person's
     * highest skill through {@code Civilization.titleFor}. No skill
     * above 0 (a baby) returns null. There is no scouting skill, so
     * "Scout" never arises; "Medic" is the engine's "Healer".
     */
    private static String roleFor(Sim sim, Person p) {
        String named = sim.civilization.specialists.get(p.id);
        if (named != null && !named.isEmpty()) {
            return displayRole(named);
        }
        Types.Skill best = null;
        double bestValue = 0;
        for (Types.Skill s : Types.Skill.values()) {
            double v = p.skill(s);
            if (v > bestValue) {
                bestValue = v;
                best = s;
            }
        }
        if (best == null) {
            return null;
        }
        return displayRole(Civilization.titleFor(best));
    }

    /** "the fisher" -> "Fisher"; "the fire-keeper" -> "Fire-keeper". */
    private static String displayRole(String title) {
        String t = title == null ? "" : title.trim();
        if (t.toLowerCase(Locale.ROOT).startsWith("the ")) {
            t = t.substring(4);
        }
        if (t.isEmpty()) {
            return t;
        }
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** Highest skill by value, or null when no skill is above 0. */
    private static Types.Skill topSkill(Person p) {
        Types.Skill best = null;
        double bestValue = 0;
        for (Types.Skill s : Types.Skill.values()) {
            double v = p.skill(s);
            if (v > bestValue) {
                bestValue = v;
                best = s;
            }
        }
        return best;
    }

    private static int topSkillLevel(Person p) {
        Types.Skill best = topSkill(p);
        return best == null ? 0 : (int) p.skill(best);
    }

    /** "Climbing 42" — skill name + level, the same format as the
     *  survivor entry's Skills line; "None yet" when no skill is
     *  above 0. */
    private static String topSkillText(Person p) {
        Types.Skill best = topSkill(p);
        if (best == null) {
            return "None yet";
        }
        return pretty(best.name()) + " " + (int) p.skill(best);
    }

    /** Enum-name prettifying, mirroring {@code WikiUi.pretty}
     *  locally (the roster does the same): "FIRE_MAKING" ->
     *  "Fire making". */
    private static String pretty(String enumName) {
        if (enumName == null) {
            return "";
        }
        String s = enumName.toLowerCase(Locale.US).replace('_', ' ');
        if (s.isEmpty()) {
            return s;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------ view help

    /** Weight-1 cell params, the same as {@code compareTable} uses
     *  for its label and value cells. */
    private static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** 1dp hairline in the hairline colour, as in {@code compareTable}. */
    private static View hairline(Context ctx) {
        View divider = new View(ctx);
        divider.setBackgroundColor(CodexTheme.LINE_HAIRLINE);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.STROKE_1)));
        return divider;
    }
}

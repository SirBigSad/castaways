package com.castaway.sim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Sim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Search tab (CODEX-DESIGN.md 5.6; rule 3: "Search is the front door").
 *
 * <p>One input at the top, recent searches under it while the query is
 * empty, and results grouped by type with the key number on the right of
 * each row. This tab IS the search home now: the old search was an overlay
 * on every page (resultsScroll over mainScroll, inventory rows 8-10) and
 * the old pill search in the top bar (inventory row 2) goes away with the
 * old chrome.
 *
 * <p>Presentation only: every colour, size, radius and face comes from
 * {@link CodexTheme} / {@link CodexWidgets}. No raw hex, font name or
 * spacing literal lives in this file.
 *
 * <p>Search matching itself is NOT reimplemented here. Typing calls
 * {@link CodexNav#search(String)}, implemented by the activity as a
 * wrapper around the existing {@code collectSearchHits} (MainActivity
 * ~L871-1024); this renderer only presents its results. The sim is
 * read-only: no RNG consumed, no state mutated, nothing stored in it.
 *
 * <p>Expected mapping from {@code collectSearchHits} hit types to the
 * {@link CodexNav.CodexSearchHit} contract (group + keyNumber), for the
 * activity-side {@code nav.search()} implementation. Verified against
 * the engine fields — every hit type below can yield both:
 * <ul>
 *   <li>person (PERSON) -&gt; group "Survivors", key number health %
 *       ({@code p.body.overallHealth()}, 0-100, rendered "72%").</li>
 *   <li>place (PLACE, discovered only) -&gt; group "Places", key number
 *       null. No danger field exists anywhere in the sim (inventory row
 *       163 / reconciliation B-9), so none is invented.</li>
 *   <li>faction (FACTION, active only) -&gt; group "Survivors", key number
 *       member count ({@code f.memberIds.size()}, e.g. "5"). There is no
 *       "Groups" group in doc 5.6, and a faction is a group of survivors,
 *       so it lives under Survivors; the sub line already says
 *       "Faction · N members".</li>
 *   <li>tool (TOOL) -&gt; group "Items", key number condition %
 *       ({@code (int) t.condition}, e.g. "82%").</li>
 *   <li>food store (FOOD) -&gt; group "Items", key number meals in store
 *       ({@code (int) f.meals}, e.g. "14") — the key number per doc
 *       rule 2 (resource -&gt; quantity in stock).</li>
 *   <li>structure (STRUCTURE, -&gt; Camp page today) -&gt; group "Places",
 *       key number condition % ({@code (int) s.condition}, e.g. "64%";
 *       structures carry a 0-100 condition, shown today in the place
 *       page's "Built here" rows, inventory row 172).</li>
 *   <li>system pages (ESCAPE, KNOWLEDGE, PAST, BEYOND, WORKS, PLAY,
 *       MIND, SKY, ARRIVALS, ECOLOGY) -&gt; group "Events", key number
 *       null. They are not events in the log sense, but "Events" is the
 *       closest of the four doc 5.6 groups and no fifth group exists.</li>
 * </ul>
 * Grouping here is driven by {@code hit.group} alone (never by kind),
 * in the fixed order Survivors, Items, Places, Events; only groups with
 * hits are shown. A hit whose group is none of those four is still shown
 * under its own group heading, after the known four.
 *
 * <p>Row taps: {@code hit.place != null} navigates with
 * {@link CodexNav#goPlace}; every other hit navigates with
 * {@link CodexNav#go(int, int)}. That mirrors the old overlay, where
 * place hits carried a {@code Page(PLACE, place)} and everything else a
 * {@code Page(kind, id)}.
 */
public final class CodexSearch {

    private CodexSearch() {}

    /** Prefs file, from MainActivity.uiPrefs(): getSharedPreferences("castaway-ui", MODE_PRIVATE). */
    private static final String PREFS_NAME = "castaway-ui";
    /** Recent searches persist as a string set under this key in that file. */
    private static final String RECENT_KEY = "recent_searches";
    /** Most recent searches kept (most recent first). */
    private static final int MAX_RECENT = 8;

    /** Group order (doc 5.6). Only groups with hits are shown. */
    private static final String[] GROUP_ORDER = {"Survivors", "Items", "Places", "Events"};

    /**
     * The query survives the host's 10 s re-render: render() rebuilds the
     * whole tab, and the EditText is restored from this field instead of
     * coming back empty. It is UI state only — it is never stored in the
     * sim. Focus is deliberately not re-requested here (that would pop
     * the keyboard on every re-render); the host already suppresses
     * refresh while searching.
     */
    private static String currentQuery = "";

    /** Prefills the query (category chips via {@link CodexNav#searchFor}); the tab's
     *  render() restores the input text and results from this field. */
    public static void setQuery(String q) {
        currentQuery = q == null ? "" : q;
    }

    /** The current query, for the host's back-press and refresh guards. */
    public static String query() {
        return currentQuery == null ? "" : currentQuery;
    }

    /**
     * Recent searches, most recent first. This ordered list is the source
     * of truth within a process; it is mirrored into the
     * "recent_searches" string set for durability. SharedPreferences
     * string sets are unordered, so the order across a cold restart
     * follows the set's iteration order — the list is re-seeded from the
     * set on first use and kept ordered from then on.
     */
    private static final List<String> recentOrder = new ArrayList<>();
    private static boolean recentsLoaded = false;

    /**
     * Renders the Search tab into {@code content}. {@code sim} is accepted
     * for the common renderer signature; search results come through
     * {@code nav.search()}, so the sim is not read here at all.
     */
    public static void render(final CodexNav nav, Sim sim, LinearLayout content) {
        final Context ctx = nav.context();

        final EditText input = searchInput(ctx);
        input.setText(currentQuery);
        if (currentQuery != null && !currentQuery.isEmpty()) {
            input.setSelection(currentQuery.length());
        }

        final LinearLayout recentContainer = new LinearLayout(ctx);
        recentContainer.setOrientation(LinearLayout.VERTICAL);
        recentContainer.setLayoutParams(matchWrap());

        final LinearLayout resultsContainer = new LinearLayout(ctx);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        resultsContainer.setLayoutParams(matchWrap());

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                currentQuery = s.toString();
                syncSections(recentContainer, resultsContainer);
                rebuildResults(nav, resultsContainer, currentQuery);
            }
        });
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    String q = currentQuery == null ? "" : currentQuery.trim();
                    if (!q.isEmpty()) {
                        addRecent(ctx, q);
                    }
                    InputMethodManager imm = (InputMethodManager)
                            ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                    }
                    return true;
                }
                return false;
            }
        });

        content.addView(input);
        content.addView(recentContainer);
        content.addView(resultsContainer);

        rebuildRecents(nav, recentContainer, input);
        syncSections(recentContainer, resultsContainer);
        rebuildResults(nav, resultsContainer, currentQuery);
    }

    // ------------------------------------------------------------ input

    /** The one input at the top: Codex chip styling (bg.chip, mono data text), same hint as today. */
    private static EditText searchInput(Context ctx) {
        EditText input = new EditText(ctx);
        input.setHint("Search people, places, things…");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        CodexTheme.setFace(input, CodexTheme.data(ctx));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        input.setTextColor(CodexTheme.TEXT_PRIMARY);
        input.setHintTextColor(CodexTheme.TEXT_MUTED);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CodexTheme.BG_CHIP);
        bg.setStroke(CodexTheme.dp(ctx, CodexTheme.STROKE_1), CodexTheme.LINE_HAIRLINE);
        bg.setCornerRadius(CodexTheme.dp(ctx, CodexTheme.RADIUS_PILL));
        input.setBackground(bg);
        int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        input.setPadding(padH, padV, padH, padV);
        input.setMinHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.CARD_GAP);
        input.setLayoutParams(lp);
        return input;
    }

    // ------------------------------------------------------------ sections

    /** Empty query shows recent searches only; a query hides them and shows results. */
    private static void syncSections(LinearLayout recentContainer, LinearLayout resultsContainer) {
        boolean empty = currentQuery == null || currentQuery.trim().isEmpty();
        recentContainer.setVisibility(empty ? View.VISIBLE : View.GONE);
        resultsContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------ results

    /** Rebuilds only the results section, so typing never loses input focus or the cursor. */
    private static void rebuildResults(final CodexNav nav, LinearLayout resultsContainer,
            String rawQuery) {
        final Context ctx = nav.context();
        resultsContainer.removeAllViews();
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (query.isEmpty()) {
            return;
        }
        List<CodexNav.CodexSearchHit> hits = null;
        try {
            hits = nav.search(query);
        } catch (Exception e) {
            hits = null;
        }
        if (hits == null || hits.isEmpty()) {
            // Same empty line as today (inventory row 10), with the query as typed.
            TextView empty = new TextView(ctx);
            empty.setText("Nothing on the island matches \"" + rawQuery + "\".");
            CodexTheme.setFace(empty, CodexTheme.body(ctx));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            empty.setTextColor(CodexTheme.TEXT_SECONDARY);
            empty.setLayoutParams(matchWrap());
            resultsContainer.addView(empty);
            return;
        }

        // Group by hit.group, in the fixed doc 5.6 order; unknown groups trail in encounter order.
        Map<String, List<CodexNav.CodexSearchHit>> grouped = new LinkedHashMap<>();
        for (CodexNav.CodexSearchHit hit : hits) {
            String group = hit.group == null ? "" : hit.group;
            List<CodexNav.CodexSearchHit> list = grouped.get(group);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(group, list);
            }
            list.add(hit);
        }
        List<String> orderedGroups = new ArrayList<>();
        for (String group : GROUP_ORDER) {
            if (grouped.containsKey(group)) {
                orderedGroups.add(group);
            }
        }
        for (String group : grouped.keySet()) {
            boolean known = false;
            for (String knownGroup : GROUP_ORDER) {
                if (knownGroup.equals(group)) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                orderedGroups.add(group);
            }
        }

        for (String group : orderedGroups) {
            List<CodexNav.CodexSearchHit> rows = grouped.get(group);
            if (rows == null || rows.isEmpty()) {
                continue;
            }
            resultsContainer.addView(CodexWidgets.sectionHeader(ctx, group));
            for (int i = 0; i < rows.size(); i++) {
                resultsContainer.addView(resultRow(nav, ctx, rows.get(i), rawQuery));
                if (i < rows.size() - 1) {
                    resultsContainer.addView(hairline(ctx));
                }
            }
        }
    }

    /** One result row: label, sub line, key number on the right in mono (when non-null). Whole row tappable. */
    private static LinearLayout resultRow(final CodexNav nav, Context ctx,
            final CodexNav.CodexSearchHit hit, final String rawQuery) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        row.setPadding(0, padV, 0, padV);
        row.setLayoutParams(matchWrap());

        LinearLayout text = new LinearLayout(ctx);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        text.setLayoutParams(textParams);

        TextView label = new TextView(ctx);
        label.setText(hit.label == null ? "" : hit.label);
        CodexTheme.setFace(label, CodexTheme.heading(ctx));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        label.setTextColor(CodexTheme.TEXT_PRIMARY);
        text.addView(label);

        if (hit.sub != null && !hit.sub.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(hit.sub);
            CodexTheme.setFace(sub, CodexTheme.body(ctx));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
            sub.setTextColor(CodexTheme.TEXT_SECONDARY);
            text.addView(sub);
        }
        row.addView(text);

        if (hit.keyNumber != null && !hit.keyNumber.isEmpty()) {
            TextView key = new TextView(ctx);
            key.setText(hit.keyNumber);
            CodexTheme.setFace(key, CodexTheme.data(ctx));
            key.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
            key.setTextColor(CodexTheme.TEXT_PRIMARY);
            key.setGravity(Gravity.END);
            LinearLayout.LayoutParams keyParams = wrapWrap();
            keyParams.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
            key.setLayoutParams(keyParams);
            row.addView(key);
        }

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String q = rawQuery == null ? "" : rawQuery.trim();
                if (!q.isEmpty()) {
                    addRecent(nav.context(), q);
                }
                if (hit.place != null) {
                    nav.goPlace(hit.place);
                } else {
                    nav.go(hit.kind, hit.id);
                }
            }
        });
        return row;
    }

    // ------------------------------------------------------------ recents

    /** Recent searches under the input, shown only while the query is empty. */
    private static void rebuildRecents(final CodexNav nav, final LinearLayout recentContainer,
            final EditText input) {
        final Context ctx = nav.context();
        recentContainer.removeAllViews();
        loadRecents(ctx);

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setLayoutParams(matchWrap());

        TextView header = CodexWidgets.sectionHeader(ctx, "Recent searches");
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.setLayoutParams(headerParams);
        headerRow.addView(header);

        if (!recentOrder.isEmpty()) {
            TextView clear = CodexWidgets.chip(ctx, "Clear", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    clearRecents(ctx);
                    rebuildRecents(nav, recentContainer, input);
                }
            });
            headerRow.addView(clear);
        }
        recentContainer.addView(headerRow);

        if (recentOrder.isEmpty()) {
            TextView none = new TextView(ctx);
            none.setText("No recent searches yet.");
            CodexTheme.setFace(none, CodexTheme.body(ctx));
            none.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            none.setTextColor(CodexTheme.TEXT_MUTED);
            none.setLayoutParams(matchWrap());
            recentContainer.addView(none);
            return;
        }

        for (final String term : new ArrayList<>(recentOrder)) {
            TextView chip = CodexWidgets.chip(ctx, term, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // Re-runs the search: setting the input text fires the
                    // watcher, which rebuilds results; move it to the front.
                    addRecent(ctx, term);
                    input.setText(term);
                    input.setSelection(term.length());
                }
            });
            LinearLayout.LayoutParams chipParams = wrapWrap();
            chipParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chip.setLayoutParams(chipParams);
            recentContainer.addView(chip);
        }
    }

    private static void loadRecents(Context ctx) {
        if (recentsLoaded) {
            return;
        }
        recentsLoaded = true;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        java.util.Set<String> stored = prefs.getStringSet(RECENT_KEY, null);
        if (stored != null) {
            recentOrder.addAll(stored);
        }
    }

    /** Records a search: most recent first, de-duplicated, capped at 8, persisted. */
    private static void addRecent(Context ctx, String query) {
        loadRecents(ctx);
        String term = query == null ? "" : query.trim();
        if (term.isEmpty()) {
            return;
        }
        for (int i = recentOrder.size() - 1; i >= 0; i--) {
            if (recentOrder.get(i).equalsIgnoreCase(term)) {
                recentOrder.remove(i);
            }
        }
        recentOrder.add(0, term);
        while (recentOrder.size() > MAX_RECENT) {
            recentOrder.remove(recentOrder.size() - 1);
        }
        saveRecents(ctx);
    }

    private static void clearRecents(Context ctx) {
        loadRecents(ctx);
        recentOrder.clear();
        saveRecents(ctx);
    }

    private static void saveRecents(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putStringSet(RECENT_KEY, new LinkedHashSet<>(recentOrder)).apply();
    }

    // ------------------------------------------------------------ layout help

    private static View hairline(Context ctx) {
        View divider = new View(ctx);
        divider.setBackgroundColor(CodexTheme.LINE_HAIRLINE);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.STROKE_1)));
        return divider;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }
}

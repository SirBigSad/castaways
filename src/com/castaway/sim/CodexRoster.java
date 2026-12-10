package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.BeyondIsland;
import com.castaway.sim.engine.Civilization;
import com.castaway.sim.engine.Faction;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Survivors tab (CODEX-DESIGN.md 5.2): the roster grid. NEW screen —
 * inventory C-3 flags that no survivors roster exists today (home lists
 * people in rows 91 and 93, but there is no roster page, no grid, no
 * sort, no status filter). The cards are built from the same rows: the
 * activity line is {@code addPersonActivityRow}'s text (activity detail,
 * else the prettified activity), the deceased rows are home's
 * "Remembered" list (row 93), and the departed are the escape page's
 * sailed-away list (row 213 / C-11).
 *
 * <p>Presentation comes from {@link CodexWidgets} + {@link CodexTheme}
 * only. No sim state is mutated and no RNG is consumed. The enum-name
 * prettifying mirrors {@code WikiUi.pretty} locally — the given compile
 * classpath has no {@code WikiUi} on it.
 *
 * <p>Mockup card (v1.8.8): a landscape avatar tile (glyph, coloured
 * border), first name only, big serif health % in the health colour,
 * and the 4-segment mini vitals bar — no caption, no activity line,
 * no status chip for the living. A dead card is dimmed with a
 * "Died D9" chip and no % or bars; a departed card carries a
 * "Sailed D9" chip the same way.
 *
 * <h2>Scaling (v1.8.11, doc 4.5)</h2>
 * <p>Three bands, keyed on the total roster size ({@code sim.people.size()}):
 * up to 12 people the flat 2-per-row card grid below, unchanged; 13–49 the
 * same cards grouped by the {@link CodexPrefs#getRosterGrouping} key with
 * collapsible group headers; 50+ dense list rows (one row per person:
 * small portrait or glyph, first name, status dot + word, health % in
 * mono), groups still collapsible. Grouping keys are status (Critical /
 * Watch / Good / Inactive, worst first), place ({@code Person.location}),
 * faction ({@link Faction#of}, unaffiliated under "No faction") and role
 * (the same derivation {@code CodexSurvivor.roleFor} uses — replicated
 * here because that method is private; no role invented, no role at all
 * for a person with no skill above 0, grouped under "No role"). There is
 * no camp entity in the engine, so there are no multi-camp groups.
 * Collapsed-group state lives in a static set, so it survives the app's
 * 10 s full-page rebuild; virtualisation is out of scope for this pass.
 *
 * <p>A status strip ({@link CodexWidgets#statusStrip}) sits on top of the
 * roster with the §4.2 counts; tapping a count filters to that status.
 * A bulk-alert banner ({@link CodexWidgets#bulkAlertBanner}) shows when
 * at least 2 living people share one problem (dehydrated / starving /
 * critical health / injured — largest group wins, ties go dehydrated
 * first); its "View" action filters the list to exactly those people.
 *
 * <p>Card borders carry the §4.2 status for living cards: Watch gets a
 * yellow border, Critical a rose border, Good the default hairline.
 * No status chip is added to living cards (mockup rule). Deceased /
 * departed rendering is unchanged (dimmed + "Died D9" / "Sailed D9").
 *
 * <p>Cross-chunk filter API (Island home and the map call these):
 * {@link #setStatusFilter} and {@link #setPlaceFilter} set filters that
 * {@link #render} applies on top of the existing filter row; tapping
 * "All" in the filter row clears them (and the bulk-alert problem
 * filter) too.
 *
 * <h2>Status — derived, never stored</h2>
 * <p>No engine status enum exists (inventory finding (b)). The chip is
 * derived from real fields, checked in this order:
 * <ol>
 *   <li>{@code Departed} — {@code p.departed} (checked first, because
 *       {@code Sim.depart} also sets {@code alive = false}).</li>
 *   <li>{@code Deceased} — {@code !p.alive}.</li>
 *   <li>{@code Injured} — {@code body.overallHealth() < 50} OR
 *       {@code body.conditions} is non-empty (a live condition, however
 *       mild, counts — it is what the person page lists under
 *       "Conditions").</li>
 *   <li>{@code Exploring} — {@code activity == EXPLORE}.</li>
 *   <li>{@code Resting} — {@code activity} is REST, SLEEP, WITHDRAWN
 *       or IDLE (doing nothing counts as resting).</li>
 *   <li>{@code Working} — every other live activity (foraging, fishing,
 *       building, cooking, care, teaching, leading, …).</li>
 * </ol>
 * {@code Missing} (doc 5.2) is backed by the far-island missing list:
 * {@code BeyondIsland.isMissing} — crews lost on a canoe trip
 * (inventory row 233) — so the mockup's Missing filter is real, not
 * invented. It shows living people currently missing at sea.
 *
 * <h2>Mini vitals bar — one 4-segment bar per card</h2>
 * <p>Four segments side by side, each segment's width proportional to
 * its value and coloured by its stat colour (doc 9.3). The mockup
 * shows the segments with no caption: the exact numbers live on the
 * person's page, and the big health % above the bar is the card's
 * number. Backing fields:
 * <ul>
 *   <li>Health — {@code body.overallHealth()} (0–100, worst-part weighted).</li>
 *   <li>Water — {@code body.hydration} (0–100, the slow hydration vital).</li>
 *   <li>Food — {@code body.hunger} (0–100, need satisfaction:
 *       100 = fully satisfied, so a full segment means well fed).</li>
 *   <li>Energy — {@code body.energy} (0–100 fatigue reserve).</li>
 * </ul>
 * For the deceased the body fields hold their final frozen values, so
 * the bar still shows — the card is greyed by the DECEASED portrait
 * state and muted name instead.
 *
 * <h2>Days survived</h2>
 * <p>Founders arrived on day 1: alive to {@code sim.elapsedMinutes},
 * dead to {@code deathMinute}, departed to {@code departedMinute},
 * all as {@code minute / 1440 + 1}. Island-born babies
 * ({@code motherId >= 0}) have no birth-minute field, so their days
 * lived are {@code ageYears * 365 + ageDays} — the same age-in-days
 * {@code Development} computes; for a dead island-born child the age
 * is frozen at death.
 *
 * <h2>Sort</h2>
 * <p>Health sorts worst-first (lowest health at the top, so the people
 * who need attention come first); name sorts A–Z by full name; days
 * survived sorts longest first. Sort and status-filter state live in
 * private static fields, like the log filter, so they survive the
 * app's 10 s re-render.
 */
public final class CodexRoster {

    private CodexRoster() {}

    public static final String SORT_HEALTH = "Health";
    public static final String SORT_NAME = "Name";
    public static final String SORT_DAYS = "Days survived";

    private static final String[] SORTS = { SORT_HEALTH, SORT_NAME, SORT_DAYS };

    public static final String STATUS_ALL = "All";
    public static final String STATUS_WORKING = "Working";
    public static final String STATUS_EXPLORING = "Exploring";
    public static final String STATUS_RESTING = "Resting";
    public static final String STATUS_INJURED = "Injured";
    public static final String STATUS_DECEASED = "Deceased";
    public static final String STATUS_DEPARTED = "Departed";
    public static final String STATUS_MISSING = "Missing";

    /** The mockup filter row: All / Injured / Missing (+ the Sort chip).
     *  "Missing" is backed by the far-island missing list
     *  ({@link BeyondIsland#isMissing} — lost canoe crews), not invented.
     *  The other statuses (Working / Exploring / Resting / Deceased /
     *  Departed) have no chip of their own in the mockup row; everyone
     *  still shows under All, and the dead / departed carry Died /
     *  Sailed chips on their cards. */
    private static final String[] STATUS_FILTERS = {
        STATUS_ALL, STATUS_INJURED, STATUS_MISSING
    };

    private static String sort = SORT_HEALTH;
    private static String statusFilter = STATUS_ALL;

    /** Scaling bands (doc 4.5): flat grid at or below this size. */
    private static final int FLAT_GRID_MAX = 12;
    /** Dense list rows at or above this size. */
    private static final int DENSE_LIST_MIN = 50;

    /** Bulk-alert problem kinds (internal problem filter, task 2). */
    private static final int PROBLEM_NONE = 0;
    private static final int PROBLEM_DEHYDRATED = 1;
    private static final int PROBLEM_STARVING = 2;
    private static final int PROBLEM_CRITICAL_HEALTH = 3;
    private static final int PROBLEM_INJURED = 4;

    /** Cross-chunk filters (tasks 4–5): null means no filter. Set by
     *  {@link #setStatusFilter} / {@link #setPlaceFilter} (Island home
     *  and the map) and by the status strip / bulk-alert "View" action.
     *  Applied on top of the filter-row filter in {@link #passesFilter}.
     *  Cleared by tapping "All" in the filter row. */
    private static CodexWidgets.Status statusFilterExternal = null;
    private static Types.Place placeFilter = null;
    private static int problemFilter = PROBLEM_NONE;

    /** Collapsed groups, keyed "grouping|group name" so the same name
     *  under two groupings does not collide. Survives the 10 s rebuild. */
    private static final Set<String> collapsedGroups = new HashSet<>();

    /** Cross-chunk API (Island home chunk): filter the roster to one
     *  §4.2 status. Null clears the filter. The caller refreshes. */
    public static void setStatusFilter(CodexWidgets.Status s) {
        statusFilterExternal = s;
    }

    /** Cross-chunk API (map chunk): filter the roster to people whose
     *  current location is this place. Null clears the filter. The
     *  caller refreshes (and navigates to the roster). */
    public static void setPlaceFilter(Types.Place place) {
        placeFilter = place;
    }

    /** Clear every cross-chunk / bulk-alert filter (tapping "All"). */
    private static void clearExternalFilters() {
        statusFilterExternal = null;
        placeFilter = null;
        problemFilter = PROBLEM_NONE;
    }

    /** Cycle the sort health -> name -> days -> health (the mockup's
     *  single "Sort: health" chip). */
    public static void cycleSort() {
        if (SORT_HEALTH.equals(sort)) {
            sort = SORT_NAME;
        } else if (SORT_NAME.equals(sort)) {
            sort = SORT_DAYS;
        } else {
            sort = SORT_HEALTH;
        }
    }

    /** Sort word for the "Sort: …" chip (mockup: "Sort: health"). */
    private static String sortWord() {
        if (SORT_NAME.equals(sort)) {
            return "name";
        }
        if (SORT_DAYS.equals(sort)) {
            return "days survived";
        }
        return "health";
    }

    public static void setSort(String newSort) {
        if (newSort == null) {
            sort = SORT_HEALTH;
            return;
        }
        for (String s : SORTS) {
            if (s.equals(newSort)) {
                sort = newSort;
                return;
            }
        }
        sort = SORT_HEALTH;
    }

    public static void setFilter(String newFilter) {
        if (newFilter == null) {
            statusFilter = STATUS_ALL;
            clearExternalFilters();
            return;
        }
        for (String s : STATUS_FILTERS) {
            if (s.equals(newFilter)) {
                statusFilter = newFilter;
                if (STATUS_ALL.equals(newFilter)) {
                    clearExternalFilters();
                }
                return;
            }
        }
        statusFilter = STATUS_ALL;
        clearExternalFilters();
    }

    public static void render(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        // Mockup: serif title, not a caps section label.
        TextView title = new TextView(ctx);
        title.setText("Survivors");
        CodexTheme.setFace(title, CodexTheme.title(ctx));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(title);
        content.addView(smallText(ctx,
                sim.aliveCount() + " of " + sim.people.size() + " alive."));

        content.addView(statusStrip(nav, sim));
        LinearLayout banner = bulkAlertBanner(nav, sim);
        if (banner != null) {
            content.addView(banner);
        }
        content.addView(filterRow(nav, sim));

        List<Person> people = new ArrayList<>(sim.people);
        sortPeople(people, sim);
        List<Person> visible = new ArrayList<>();
        for (Person p : people) {
            if (passesFilter(ctx, sim, p)) {
                visible.add(p);
            }
        }
        if (visible.isEmpty()) {
            content.addView(bodyText(ctx, STATUS_ALL.equals(statusFilter)
                    ? "No one has arrived on the island yet."
                    : STATUS_MISSING.equals(statusFilter)
                            ? "No one is missing right now."
                            : "No one on the island is " + statusFilter.toLowerCase(Locale.US)
                                    + " right now."));
            return;
        }

        int total = sim.people.size();
        if (total <= FLAT_GRID_MAX) {
            // Band 1 (doc 4.5): the flat 2-per-row card grid, unchanged.
            addCardGrid(nav, sim, content, visible);
            return;
        }
        // Bands 2–3: grouped — 13–49 the card grid per group, 50+ dense
        // list rows per group. Groups are collapsible in both bands.
        String grouping = CodexPrefs.getRosterGrouping(ctx);
        Map<String, List<Person>> groups = groupPeople(ctx, sim, visible, grouping);
        List<String> order = groupOrder(ctx, sim, groups, grouping);
        boolean dense = total >= DENSE_LIST_MIN;
        for (String groupName : order) {
            List<Person> members = groups.get(groupName);
            if (members == null || members.isEmpty()) {
                continue;
            }
            content.addView(groupSection(nav, sim, members, groupName, grouping, dense));
        }
    }

    /** The 2-per-row card grid (the flat roster, band 1). Extracted
     *  unchanged from the original render loop so the ≤12 layout is
     *  byte-for-byte the same view tree; group bodies reuse it too. */
    private static void addCardGrid(CodexNav nav, Sim sim, LinearLayout parent,
            List<Person> visible) {
        Context ctx = nav.context();
        for (int i = 0; i < visible.size(); i += 2) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(personCard(nav, sim, visible.get(i), true));
            if (i + 1 < visible.size()) {
                row.addView(personCard(nav, sim, visible.get(i + 1), false));
            } else {
                View spacer = new View(ctx);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                row.addView(spacer);
            }
            parent.addView(row);
        }
    }

    // ------------------------------------------------------------ status strip

    /** Status strip (doc 4.2/4.3) on top of the roster: counts by §4.2
     *  status over everyone on the island. Tapping a count filters the
     *  roster to that status (via {@link #setStatusFilter}) and refreshes. */
    private static LinearLayout statusStrip(final CodexNav nav, Sim sim) {
        Context ctx = nav.context();
        int good = 0;
        int watch = 0;
        int critical = 0;
        int inactive = 0;
        for (Person p : sim.people) {
            switch (CodexWidgets.statusFor(ctx, sim, p)) {
                case CRITICAL:
                    critical++;
                    break;
                case WATCH:
                    watch++;
                    break;
                case INACTIVE:
                    inactive++;
                    break;
                case GOOD:
                default:
                    good++;
                    break;
            }
        }
        return CodexWidgets.statusStrip(ctx, good, watch, critical, inactive,
                new CodexWidgets.StatusTapListener() {
                    @Override
                    public void onStatusTap(CodexWidgets.Status s) {
                        setStatusFilter(s);
                        nav.refresh();
                    }
                });
    }

    // ---------------------------------------------------------- bulk alert

    /** Bulk-alert banner (doc 4.5): the single largest problem shared
     *  by living people — dehydrated (water below the
     *  "water_critical_below" pref, default 25), starving (food below
     *  25), critical health (health below 25), injured (any body
     *  condition). Shown only when at least 2 people share it; ties go
     *  dehydrated first. "View" filters the list to exactly those
     *  people (problem filter on, row filter reset to All, status and
     *  place filters cleared). The old per-person attention rows are
     *  replaced by this one banner. */
    private static LinearLayout bulkAlertBanner(final CodexNav nav, Sim sim) {
        Context ctx = nav.context();
        int dehydrated = 0;
        int starving = 0;
        int criticalHealth = 0;
        int injured = 0;
        for (Person p : sim.people) {
            if (!p.alive) {
                continue;
            }
            if (isDehydrated(ctx, p)) {
                dehydrated++;
            }
            if (isStarving(p)) {
                starving++;
            }
            if (isCriticalHealth(p)) {
                criticalHealth++;
            }
            if (isInjured(p)) {
                injured++;
            }
        }
        final int problem;
        final String text;
        if (dehydrated >= 2 && dehydrated >= starving
                && dehydrated >= criticalHealth && dehydrated >= injured) {
            problem = PROBLEM_DEHYDRATED;
            text = dehydrated + " survivors are dehydrated";
        } else if (starving >= 2 && starving >= criticalHealth && starving >= injured) {
            problem = PROBLEM_STARVING;
            text = starving + " survivors are starving";
        } else if (criticalHealth >= 2 && criticalHealth >= injured) {
            problem = PROBLEM_CRITICAL_HEALTH;
            text = criticalHealth + " survivors are in critical health";
        } else if (injured >= 2) {
            problem = PROBLEM_INJURED;
            text = injured + " survivors are injured";
        } else {
            return null;
        }
        return CodexWidgets.bulkAlertBanner(ctx, text, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                statusFilterExternal = null;
                placeFilter = null;
                problemFilter = problem;
                statusFilter = STATUS_ALL;
                nav.refresh();
            }
        });
    }

    /** Water below the user's "water_critical_below" pref (default 25). */
    private static boolean isDehydrated(Context ctx, Person p) {
        return (int) Math.round(p.body.hydration) < CodexPrefs.getWaterCriticalBelow(ctx);
    }

    /** Food need-satisfaction below the critical threshold (25). */
    private static boolean isStarving(Person p) {
        return (int) Math.round(p.body.hunger) < CodexTheme.STATUS_CRITICAL_AT;
    }

    /** Health below the critical threshold (25). */
    private static boolean isCriticalHealth(Person p) {
        return healthOf(p) < CodexTheme.STATUS_CRITICAL_AT;
    }

    /** Any live body condition, however mild. */
    private static boolean isInjured(Person p) {
        return !p.body.conditions.isEmpty();
    }

    // ------------------------------------------------------------ grouping

    /** Group key for one person under the active grouping. Status uses
     *  the §4.2 word; place the person's current place; faction the
     *  faction name ("No faction" when unaffiliated); role the derived
     *  role ("No role" when there is none). No camp grouping exists —
     *  there is no camp entity in the engine. */
    private static String groupKey(Context ctx, Sim sim, Person p, String grouping) {
        if (CodexPrefs.GROUPING_PLACE.equals(grouping)) {
            return pretty(p.location.name());
        }
        if (CodexPrefs.GROUPING_FACTION.equals(grouping)) {
            Faction f = Faction.of(sim, p);
            return f == null || f.name == null || f.name.isEmpty() ? "No faction" : f.name;
        }
        if (CodexPrefs.GROUPING_ROLE.equals(grouping)) {
            String role = roleFor(sim, p);
            return role == null || role.isEmpty() ? "No role" : role;
        }
        return statusWord(CodexWidgets.statusFor(ctx, sim, p));
    }

    /** Group the visible people, preserving first-seen order inside
     *  each group (the roster sort already ran over the whole list). */
    private static Map<String, List<Person>> groupPeople(Context ctx, Sim sim,
            List<Person> visible, String grouping) {
        Map<String, List<Person>> groups = new LinkedHashMap<>();
        for (Person p : visible) {
            String key = groupKey(ctx, sim, p, grouping);
            List<Person> members = groups.get(key);
            if (members == null) {
                members = new ArrayList<>();
                groups.put(key, members);
            }
            members.add(p);
        }
        return groups;
    }

    /** Group order: status grouping is Critical → Watch → Good →
     *  Inactive (§4.2 default sort); every other grouping orders its
     *  groups by worst status inside the group, ties broken by group
     *  name A–Z. */
    private static List<String> groupOrder(final Context ctx, final Sim sim,
            final Map<String, List<Person>> groups, String grouping) {
        List<String> order = new ArrayList<>(groups.keySet());
        if (CodexPrefs.GROUPING_STATUS.equals(grouping)) {
            final String[] fixed = {"Critical", "Watch", "Good", "Inactive"};
            Collections.sort(order, new Comparator<String>() {
                @Override
                public int compare(String a, String b) {
                    return indexOf(fixed, a) - indexOf(fixed, b);
                }
            });
            return order;
        }
        Collections.sort(order, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int worstA = worstStatusRank(ctx, sim, groups.get(a));
                int worstB = worstStatusRank(ctx, sim, groups.get(b));
                if (worstA != worstB) {
                    return worstA - worstB;
                }
                return a.compareTo(b);
            }
        });
        return order;
    }

    private static int indexOf(String[] values, String wanted) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(wanted)) {
                return i;
            }
        }
        return values.length;
    }

    /** Worst (lowest) §4.2 rank in a group: Critical 0, Watch 1,
     *  Good 2, Inactive 3. */
    private static int worstStatusRank(Context ctx, Sim sim, List<Person> members) {
        int worst = 3;
        if (members == null) {
            return worst;
        }
        for (Person p : members) {
            worst = Math.min(worst, statusRank(CodexWidgets.statusFor(ctx, sim, p)));
        }
        return worst;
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

    /** Word for a §4.2 status (colour is never shown alone, doc 3.9). */
    private static String statusWord(CodexWidgets.Status s) {
        switch (s) {
            case CRITICAL:
                return "Critical";
            case WATCH:
                return "Watch";
            case INACTIVE:
                return "Inactive";
            case GOOD:
            default:
                return "Good";
        }
    }

    /** Colour for a §4.2 status (CodexTheme tokens only). */
    private static int statusColor(CodexWidgets.Status s) {
        switch (s) {
            case CRITICAL:
                return CodexTheme.STATUS_CRITICAL;
            case WATCH:
                return CodexTheme.STATUS_WATCH;
            case INACTIVE:
                return CodexTheme.STATUS_INACTIVE;
            case GOOD:
            default:
                return CodexTheme.STATUS_GOOD;
        }
    }

    /** One collapsible group: header (worst-status colour dot + group
     *  name + count + worst-status word when the grouping is not
     *  status itself + chevron) over the group's rows. Tapping the
     *  header toggles the rows; collapsed state persists in
     *  {@link #collapsedGroups} across the 10 s rebuild. */
    private static LinearLayout groupSection(final CodexNav nav, Sim sim,
            List<Person> members, String groupName, String grouping, boolean dense) {
        Context ctx = nav.context();
        CodexWidgets.Status worst = worstStatus(ctx, sim, members);
        final String collapseKey = grouping + "|" + groupName;
        final boolean initiallyCollapsed = collapsedGroups.contains(collapseKey);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        if (dense) {
            for (Person p : members) {
                body.addView(denseRow(nav, sim, p));
            }
        } else {
            addCardGrid(nav, sim, body, members);
        }
        body.setVisibility(initiallyCollapsed ? View.GONE : View.VISIBLE);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setFocusable(true);
        header.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        header.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        View dot = new View(ctx);
        GradientDrawable dotShape = new GradientDrawable();
        dotShape.setShape(GradientDrawable.OVAL);
        dotShape.setColor(statusColor(worst));
        dot.setBackground(dotShape);
        int dotSize = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        dot.setLayoutParams(dotParams);
        header.addView(dot);

        TextView title = new TextView(ctx);
        title.setText(groupName + " · " + members.size());
        CodexTheme.setFace(title, CodexTheme.heading(ctx));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        title.setLayoutParams(titleParams);
        header.addView(title);

        if (!CodexPrefs.GROUPING_STATUS.equals(grouping)) {
            TextView worstView = new TextView(ctx);
            worstView.setText(statusWord(worst));
            CodexTheme.setFace(worstView, CodexTheme.data(ctx));
            worstView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
            worstView.setTextColor(statusColor(worst));
            LinearLayout.LayoutParams worstParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            worstParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            worstView.setLayoutParams(worstParams);
            header.addView(worstView);
        }

        final TextView chevron = new TextView(ctx);
        chevron.setText(initiallyCollapsed ? "▸" : "▾");
        CodexTheme.setFace(chevron, CodexTheme.title(ctx));
        chevron.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        chevron.setTextColor(CodexTheme.TEXT_MUTED);
        header.addView(chevron);

        final View bodyView = body;
        header.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean open = bodyView.getVisibility() != View.VISIBLE;
                bodyView.setVisibility(open ? View.VISIBLE : View.GONE);
                chevron.setText(open ? "▾" : "▸");
                if (open) {
                    collapsedGroups.remove(collapseKey);
                } else {
                    collapsedGroups.add(collapseKey);
                }
            }
        });

        LinearLayout section = new LinearLayout(ctx);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        section.addView(header);
        section.addView(body);
        return section;
    }

    /** Worst §4.2 status among a group's members. */
    private static CodexWidgets.Status worstStatus(Context ctx, Sim sim,
            List<Person> members) {
        CodexWidgets.Status worst = CodexWidgets.Status.GOOD;
        int worstRank = 2;
        if (members == null) {
            return worst;
        }
        for (Person p : members) {
            CodexWidgets.Status s = CodexWidgets.statusFor(ctx, sim, p);
            int rank = statusRank(s);
            if (rank < worstRank) {
                worstRank = rank;
                worst = s;
            }
        }
        return worst;
    }

    // ------------------------------------------------------------ dense rows

    /** One dense list row (50+ band, doc 4.5): small portrait or glyph,
     *  first name, status dot + word, health % in mono. Deceased /
     *  departed rows stay dimmed and show "Died D9" / "Sailed D9"
     *  instead of a health %. Tapping opens the person's page. */
    private static LinearLayout denseRow(final CodexNav nav, Sim sim, final Person p) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        row.setLayoutParams(rowParams);
        row.setClickable(true);
        row.setFocusable(true);
        row.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nav.go(CodexNav.PAGE_PERSON, p.id);
            }
        });

        int health = healthOf(p);
        CodexWidgets.PortraitState state;
        if (!p.alive && !p.departed) {
            state = CodexWidgets.PortraitState.DECEASED;
        } else if (p.alive && health < CodexTheme.VITALS_MAX / 2) {
            state = CodexWidgets.PortraitState.DANGER;
        } else {
            state = CodexWidgets.PortraitState.NORMAL;
        }
        Bitmap portraitBitmap = null;
        try {
            portraitBitmap = nav.portraitFor(p.fullName());
        } catch (Exception ignored) {
            // No portrait: the raised placeholder background shows.
        }
        View portraitView = CodexWidgets.portraitOrGlyph(ctx, portraitBitmap, state);
        int portraitSize = CodexTheme.dp(ctx, CodexTheme.SPACE_32);
        LinearLayout.LayoutParams portraitParams = new LinearLayout.LayoutParams(
                portraitSize, portraitSize);
        portraitParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        portraitView.setLayoutParams(portraitParams);
        portraitView.setContentDescription(p.fullName() + ", " + statusOf(p)
                + ", health " + health + "%");
        row.addView(portraitView);

        TextView name = new TextView(ctx);
        name.setText(p.firstName);
        CodexTheme.setFace(name, CodexTheme.heading(ctx));
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        name.setTextColor(!p.alive ? CodexTheme.TEXT_MUTED : CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        name.setLayoutParams(nameParams);
        row.addView(name);

        TextView statusChip = CodexWidgets.statusChip(ctx,
                CodexWidgets.statusFor(ctx, sim, p));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        chipParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        statusChip.setLayoutParams(chipParams);
        row.addView(statusChip);

        TextView number = new TextView(ctx);
        if (!p.alive && !p.departed) {
            number.setText("Died D" + (p.deathMinute / Sim.DAY_MINUTES + 1));
        } else if (p.departed) {
            number.setText("Sailed D" + (p.departedMinute / Sim.DAY_MINUTES + 1));
        } else {
            number.setText(health + "%");
        }
        CodexTheme.setFace(number, CodexTheme.data(ctx));
        number.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        number.setTextColor(!p.alive ? CodexTheme.TEXT_MUTED : CodexTheme.TEXT_PRIMARY);
        row.addView(number);

        if (!p.alive) {
            row.setAlpha(CodexTheme.DIMMED_ALPHA);
        }
        return row;
    }

    // ------------------------------------------------------------ role (derived)

    /** Role, derived exactly as {@code CodexSurvivor.roleFor} derives
     *  it (that method is private, so the derivation is replicated
     *  here — same sources, same order): the camp's named specialist
     *  title when Civilization has named one, else the person's
     *  highest skill through {@link Civilization#titleFor}. No skill
     *  above 0 (a baby) → null. No roles are invented: the titles are
     *  Fisher / Forager / Fire-keeper / Builder / Cook / Water-finder /
     *  Tool-maker / Hunter / Healer / Herb-keeper / Swimmer / Climber /
     *  Knot-tier / Preserver / Speaker / Teacher. */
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

    // ------------------------------------------------------------ chip rows

    /** The mockup's single filter row: "All N" (ember when active) /
     *  "Injured" / "Missing" / "Sort: health" (taps cycle the sort). */
    private static HorizontalScrollView filterRow(final CodexNav nav, final Sim sim) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView all = CodexWidgets.chip(ctx, "All " + sim.people.size(),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setFilter(STATUS_ALL);
                        nav.refresh();
                    }
                });
        if (STATUS_ALL.equals(statusFilter)) {
            all.setTextColor(CodexTheme.ACCENT_EMBER);
        }
        row.addView(withChipMargins(ctx, all));
        TextView injured = CodexWidgets.chip(ctx, STATUS_INJURED,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setFilter(STATUS_INJURED);
                        nav.refresh();
                    }
                });
        if (STATUS_INJURED.equals(statusFilter)) {
            injured.setTextColor(CodexTheme.ACCENT_EMBER);
        }
        row.addView(withChipMargins(ctx, injured));
        TextView missing = CodexWidgets.chip(ctx, STATUS_MISSING,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setFilter(STATUS_MISSING);
                        nav.refresh();
                    }
                });
        if (STATUS_MISSING.equals(statusFilter)) {
            missing.setTextColor(CodexTheme.ACCENT_EMBER);
        }
        row.addView(withChipMargins(ctx, missing));
        TextView sortChip = CodexWidgets.chip(ctx, "Sort: " + sortWord(),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        cycleSort();
                        nav.refresh();
                    }
                });
        row.addView(withChipMargins(ctx, sortChip));
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(row);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private static TextView withChipMargins(Context ctx, TextView chip) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        chip.setLayoutParams(lp);
        return chip;
    }

    /** True when this person passes the active mockup-row filter AND
     *  every cross-chunk / bulk-alert filter (status, place, problem).
     *  Tapping "All" clears the cross-chunk filters (see
     *  {@link #setFilter}), so All shows everyone again. */
    private static boolean passesFilter(Context ctx, Sim sim, Person p) {
        if (STATUS_INJURED.equals(statusFilter)) {
            if (!STATUS_INJURED.equals(statusOf(p))) {
                return false;
            }
        } else if (STATUS_MISSING.equals(statusFilter)) {
            if (!BeyondIsland.isMissing(sim, p.id)) {
                return false;
            }
        }
        if (statusFilterExternal != null
                && CodexWidgets.statusFor(ctx, sim, p) != statusFilterExternal) {
            return false;
        }
        if (placeFilter != null && p.location != placeFilter) {
            return false;
        }
        if (problemFilter != PROBLEM_NONE && !hasProblem(ctx, p, problemFilter)) {
            return false;
        }
        return true;
    }

    private static boolean hasProblem(Context ctx, Person p, int problem) {
        switch (problem) {
            case PROBLEM_DEHYDRATED:
                return isDehydrated(ctx, p);
            case PROBLEM_STARVING:
                return isStarving(p);
            case PROBLEM_CRITICAL_HEALTH:
                return isCriticalHealth(p);
            case PROBLEM_INJURED:
                return isInjured(p);
            case PROBLEM_NONE:
            default:
                return true;
        }
    }

    private static HorizontalScrollView chipRow(final CodexNav nav, String[] labels,
            final String active, final boolean isSortRow) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (final String label : labels) {
            TextView chip = CodexWidgets.chip(ctx, label, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSortRow) {
                        setSort(label);
                    } else {
                        setFilter(label);
                    }
                    nav.refresh();
                }
            });
            if (label.equals(active)) {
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

    // ------------------------------------------------------------ sorting

    private static void sortPeople(List<Person> people, final Sim sim) {
        if (SORT_NAME.equals(sort)) {
            Collections.sort(people, new Comparator<Person>() {
                @Override
                public int compare(Person a, Person b) {
                    return a.fullName().compareTo(b.fullName());
                }
            });
        } else if (SORT_DAYS.equals(sort)) {
            Collections.sort(people, new Comparator<Person>() {
                @Override
                public int compare(Person a, Person b) {
                    return daysSurvived(sim, b) - daysSurvived(sim, a);
                }
            });
        } else {
            Collections.sort(people, new Comparator<Person>() {
                @Override
                public int compare(Person a, Person b) {
                    return healthOf(a) - healthOf(b);
                }
            });
        }
    }

    // ------------------------------------------------------------ one card

    private static LinearLayout personCard(final CodexNav nav, Sim sim, final Person p,
            boolean firstInRow) {
        Context ctx = nav.context();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        if (firstInRow) {
            cardParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        } else {
            cardParams.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        }
        cardParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.CARD_GAP);
        card.setLayoutParams(cardParams);
        if (p.alive && !p.departed) {
            // Mockup rule (v1.8.11): the card border carries the §4.2
            // status — Watch yellow, Critical rose, Good the default
            // hairline. No status chip on living cards. Deceased /
            // departed cards keep the entry-card border (dimmed below).
            CodexWidgets.Status status = CodexWidgets.statusFor(ctx, sim, p);
            if (status == CodexWidgets.Status.WATCH
                    || status == CodexWidgets.Status.CRITICAL) {
                GradientDrawable border = new GradientDrawable();
                border.setColor(CodexTheme.BG_SURFACE);
                border.setStroke(CodexTheme.dp(ctx, CodexTheme.STROKE_2),
                        statusColor(status));
                border.setCornerRadius(CodexTheme.dp(ctx, CodexTheme.RADIUS_CARD));
                card.setBackground(border);
            }
        }
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nav.go(CodexNav.PAGE_PERSON, p.id);
            }
        });

        int health = healthOf(p);
        CodexWidgets.PortraitState state;
        if (!p.alive && !p.departed) {
            state = CodexWidgets.PortraitState.DECEASED;
        } else if (p.alive && health < CodexTheme.VITALS_MAX / 2) {
            state = CodexWidgets.PortraitState.DANGER;
        } else {
            state = CodexWidgets.PortraitState.NORMAL;
        }
        Bitmap portraitBitmap = null;
        try {
            portraitBitmap = nav.portraitFor(p.fullName());
        } catch (Exception ignored) {
            // No portrait: the raised placeholder background shows.
        }
        // Mockup: a landscape avatar tile with a coloured border and a
        // person glyph when there is no photo.
        View portraitView = CodexWidgets.portraitOrGlyph(ctx, portraitBitmap, state);
        LinearLayout.LayoutParams portraitParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.ROSTER_TILE_HEIGHT));
        portraitParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        portraitView.setLayoutParams(portraitParams);
        portraitView.setContentDescription(p.fullName() + ", " + statusOf(p)
                + ", health " + health + "%");
        card.addView(portraitView);

        // Mockup: first name only.
        TextView name = new TextView(ctx);
        name.setText(p.firstName);
        CodexTheme.setFace(name, CodexTheme.heading(ctx));
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        name.setTextColor(!p.alive ? CodexTheme.TEXT_MUTED : CodexTheme.TEXT_PRIMARY);
        card.addView(name);

        if (!p.alive && !p.departed) {
            // Mockup dead card: dimmed, no health % or bars, "Died D9" chip.
            card.setAlpha(CodexTheme.DIMMED_ALPHA);
            TextView diedChip = CodexWidgets.chip(ctx,
                    "Died D" + (p.deathMinute / Sim.DAY_MINUTES + 1));
            LinearLayout.LayoutParams diedParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            diedParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            diedChip.setLayoutParams(diedParams);
            card.addView(diedChip);
            return card;
        }
        if (p.departed) {
            TextView sailedChip = CodexWidgets.chip(ctx,
                    "Sailed D" + (p.departedMinute / Sim.DAY_MINUTES + 1));
            LinearLayout.LayoutParams sailedParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            sailedParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            sailedChip.setLayoutParams(sailedParams);
            card.addView(sailedChip);
            return card;
        }

        // Mockup: big serif health % in the health colour, then the four
        // mini segment bars — no caption, no activity line, no status
        // chip (the red border + red % carry the injured state).
        TextView healthView = new TextView(ctx);
        healthView.setText(health + "%");
        CodexTheme.setFace(healthView, CodexTheme.title(ctx));
        healthView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        healthView.setTextColor(health < CodexTheme.VITALS_MAX / 2
                ? CodexTheme.STAT_DANGER : CodexTheme.STAT_HEALTH);
        card.addView(healthView);

        card.addView(vitalsSegments(ctx, p));
        return card;
    }

    /** One 4-segment bar: segment widths proportional to each vital,
     *  coloured by its stat colour; caption below gives exact numbers. */
    private static LinearLayout vitalsSegments(Context ctx, Person p) {
        int[] values = {
            healthOf(p),
            (int) Math.round(p.body.hydration),
            (int) Math.round(p.body.hunger),
            (int) Math.round(p.body.energy)
        };
        int[] colors = {
            CodexTheme.STAT_HEALTH,
            CodexTheme.STAT_WATER,
            CodexTheme.STAT_FOOD,
            CodexTheme.STAT_ENERGY
        };
        LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackgroundColor(CodexTheme.BG_CHIP);
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.VITALS_BAR_HEIGHT));
        trackParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        trackParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        track.setLayoutParams(trackParams);
        for (int i = 0; i < values.length; i++) {
            View segment = new View(ctx);
            segment.setBackgroundColor(values[i] < CodexTheme.DANGER_THRESHOLD
                    ? CodexTheme.STAT_DANGER : colors[i]);
            segment.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.max(1, values[i])));
            track.addView(segment);
        }
        return track;
    }

    private static TextView vitalsCaption(Context ctx, Person p) {
        return smallText(ctx, "H " + healthOf(p)
                + " · W " + (int) Math.round(p.body.hydration)
                + " · F " + (int) Math.round(p.body.hunger)
                + " · E " + (int) Math.round(p.body.energy));
    }

    /** The "right now" line, as {@code addPersonActivityRow} builds it:
     *  the activity detail in plain words, else the activity name. */
    private static String activityLine(Person p) {
        if (!p.alive) {
            return "";
        }
        String detail = p.activityDetail != null ? p.activityDetail.trim() : "";
        if (!detail.isEmpty()) {
            if (detail.endsWith(".")) {
                detail = detail.substring(0, detail.length() - 1);
            }
            return detail;
        }
        return pretty(p.activity.name()).toLowerCase(Locale.US);
    }

    /** {@code WikiUi.pretty}, reproduced locally (see class javadoc). */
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

    // ------------------------------------------------------------ derivation

    private static int healthOf(Person p) {
        return (int) Math.round(p.body.overallHealth());
    }

    /** Derived status; see the class javadoc for the exact rule. */
    private static String statusOf(Person p) {
        if (p.departed) {
            return STATUS_DEPARTED;
        }
        if (!p.alive) {
            return STATUS_DECEASED;
        }
        if (healthOf(p) < CodexTheme.VITALS_MAX / 2 || !p.body.conditions.isEmpty()) {
            return STATUS_INJURED;
        }
        if (p.activity == Types.Activity.EXPLORE) {
            return STATUS_EXPLORING;
        }
        if (p.activity == Types.Activity.REST || p.activity == Types.Activity.SLEEP
                || p.activity == Types.Activity.WITHDRAWN || p.activity == Types.Activity.IDLE) {
            return STATUS_RESTING;
        }
        return STATUS_WORKING;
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

    private static String daysLine(Sim sim, Person p) {
        int days = daysSurvived(sim, p);
        if (p.alive) {
            return "Day " + days + " on the island";
        }
        if (p.departed) {
            return "Survived " + days + " days";
        }
        return "Survived " + days + " days";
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
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        tv.setLayoutParams(lp);
        return tv;
    }
}

package com.castaway.sim;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * v2.0: the "More" menu (reference pages, news alerts, starting a new
 * island, past islands) and Search, in the new look.
 */
final class Extras {
    private Extras() {}

    static final String PREFS = "castaway-extras";
    static final String KEY_NEWS = "news-alerts";
    private static final String KEY_PAST = "past-islands";

    static boolean newsOn(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NEWS, true);
    }

    // ------------------------------------------------------------ past islands

    /** Keeps a short record of the island that is about to be replaced. */
    static void rememberIsland(Context c, Sim sim) {
        try {
            if (sim == null || Facts.today(sim) < 3) return;
            Facts.noteFaces(sim);
            JSONObject o = new JSONObject();
            int alive = 0, died = 0, born = 0;
            for (Person p : sim.people) {
                if (Facts.present(p)) alive++;
                if (!p.alive) died++;
                if (p.motherId >= 0) born++;
            }
            o.put("days", Facts.today(sim) + 1);
            o.put("alive", alive);
            o.put("died", died);
            o.put("born", born);
            o.put("ended", System.currentTimeMillis());
            JSONArray moments = new JSONArray();
            List<EventLog.Entry> all = sim.log.since(0);
            for (int i = all.size() - 1; i >= 0 && moments.length() < 40; i--) {
                EventLog.Entry e = all.get(i);
                if (Facts.weightOf(e) >= 70) {
                    moments.put("Day " + (Facts.day(e.minute) + 1) + ": " + Facts.split(e.text)[0]);
                }
            }
            o.put("moments", moments);
            SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            JSONArray list = new JSONArray(prefs.getString(KEY_PAST, "[]"));
            JSONArray next = new JSONArray();
            next.put(o);
            for (int i = 0; i < list.length() && i < 11; i++) next.put(list.get(i));
            prefs.edit().putString(KEY_PAST, next.toString()).apply();
        } catch (Exception ignored) {
            // A lost record must never block starting a new island.
        }
    }

    // -------------------------------------------------------------------- More

    static void more(final CodexNav nav, final Sim sim, LinearLayout page, final CodexWorld.WorldControls world) {
        final Context c = nav.context();
        Ui.add(page, Ui.backTitle(c, "More", new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goBack(); }
        }), 16, true);

        Ui.add(page, Ui.button(c, "Search people, places and events", new View.OnClickListener() {
            @Override public void onClick(View v) { nav.go(CodexNav.PAGE_SEARCH, 0); }
        }), 18, true);

        // Settings
        Ui.add(page, Ui.text(c, "This island", 20, Ui.TEXT, Ui.W_BOLD), 24, true);
        LinearLayout set = Ui.card(c, 20, 0);
        set.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
        final SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        final boolean news = prefs.getBoolean(KEY_NEWS, true);
        set.addView(menuRow(c, "News alerts", "A notification for a death, a birth, an arrival, a departure "
                + "or a newly found place.", news ? "On" : "Off", news ? Ui.GREEN : Ui.SUB, new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(KEY_NEWS, !news).apply();
                nav.refresh();
            }
        }));
        set.addView(rule(c));
        final boolean fast = sim.timeScale > 1;
        set.addView(menuRow(c, "Island speed", fast
                ? "Fast: one day of yours is " + sim.timeScale + " days on the island."
                : "Real time: one day of yours is one day on the island.",
                fast ? sim.timeScale + "\u00d7" : "1\u00d7", fast ? Ui.AMBER : Ui.GREEN, new View.OnClickListener() {
            @Override public void onClick(final View v) {
                v.setEnabled(false);
                new Thread(new Runnable() {
                    @Override public void run() {
                        try { SimStore.setSpeed(fast ? 1 : Sim.TIME_SCALE); }
                        catch (Exception e) { android.util.Log.e("Extras", "speed switch failed", e); }
                        v.post(new Runnable() { @Override public void run() { nav.refresh(); } });
                    }
                }, "castaway-speed").start();
            }
        }));
        set.addView(rule(c));
        set.addView(menuRow(c, "Start a new island", "Day " + (Facts.today(sim) + 1) + " of this one. "
                + "Its story is kept under Past islands.", "Start", Ui.CORAL, new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(c)
                        .setTitle("Start a new island?")
                        .setMessage("Ten new people wash ashore and this island stops. "
                                + "Its big moments are kept under Past islands, but you cannot go back to it.")
                        .setNegativeButton("Keep this island", null)
                        .setPositiveButton("Start new", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                rememberIsland(c, sim);
                                Screens.catchUpFromMs = 0;
                                world.resetWorld();
                            }
                        })
                        .show();
            }
        }));
        Ui.add(page, set, 12, true);

        // Reference pages (the older, detailed pages)
        Ui.add(page, Ui.text(c, "Island reference", 20, Ui.TEXT, Ui.W_BOLD), 24, true);
        Object[][] refs = {
            {"The camp", "Shelter, stores and what has been built", CodexNav.PAGE_CAMP},
            {"Food", "What there is to eat and how it keeps", CodexNav.PAGE_FOOD},
            {"Plants", "What grows here", CodexNav.PAGE_PLANTS},
            {"Animals", "What lives here, on land and in the water", CodexNav.PAGE_ANIMALS},
            {"Weather and seasons", "The sky, the tides and the year", CodexNav.PAGE_WEATHER},
            {"Couples and families", "Who is with whom", CodexNav.PAGE_PAIRS},
            {"What they have learned", "Knowledge the group has worked out", CodexNav.PAGE_KNOWLEDGE},
            {"Great works", "Big shared projects", CodexNav.PAGE_WORKS},
            {"Getting off the island", "Rafts, signals and ships", CodexNav.PAGE_ESCAPE},
            {"The island's past", "Ruins, carvings and the wreck", CodexNav.PAGE_PAST},
            {"Numbers", "Counts and charts for the whole colony", CodexNav.PAGE_STATS},
            {"Picture gallery", "Every picture in the app", CodexNav.PAGE_GALLERY},
            {"Everything else", "The full older index, with save, reload and seed", CodexNav.PAGE_CODEX_OLD},
        };
        LinearLayout list = Ui.card(c, 20, 0);
        list.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
        for (int i = 0; i < refs.length; i++) {
            final int kind = (Integer) refs[i][2];
            list.addView(menuRow(c, (String) refs[i][0], (String) refs[i][1], "Open", Ui.CORAL, new View.OnClickListener() {
                @Override public void onClick(View v) { nav.go(kind, 0); }
            }));
            if (i < refs.length - 1) list.addView(rule(c));
        }
        Ui.add(page, list, 12, true);

        // Past islands
        try {
            JSONArray past = new JSONArray(prefs.getString(KEY_PAST, "[]"));
            if (past.length() > 0) {
                Ui.add(page, Ui.text(c, "Past islands", 20, Ui.TEXT, Ui.W_BOLD), 24, true);
                for (int i = 0; i < past.length(); i++) {
                    JSONObject o = past.getJSONObject(i);
                    LinearLayout card = Ui.card(c, 20, 16);
                    int alive = o.optInt("alive");
                    card.addView(Ui.text(c, "Lasted " + o.optInt("days") + " days", 16, Ui.TEXT, Ui.W_BOLD));
                    LinearLayout.LayoutParams sp = Ui.fill();
                    sp.topMargin = Ui.dp(c, 4);
                    card.addView(Ui.text(c, (alive == 0 ? "Nobody was left" : alive + " alive at the end") + " · "
                            + o.optInt("died") + " died · " + o.optInt("born") + " born there", 14, Ui.SUB,
                            Ui.W_REGULAR), sp);
                    JSONArray m = o.optJSONArray("moments");
                    for (int k = 0; m != null && k < m.length() && k < 6; k++) {
                        LinearLayout.LayoutParams mp = Ui.fill();
                        mp.topMargin = Ui.dp(c, 8);
                        card.addView(Ui.lines(Ui.text(c, m.getString(k), 14, Ui.SUB, Ui.W_REGULAR), 2), mp);
                    }
                    Ui.add(page, card, 12, true);
                }
            }
        } catch (Exception ignored) { }
        page.addView(Ui.space(c, 1, 16));
    }

    private static View rule(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Ui.LINE);
        v.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 1))));
        return v;
    }

    private static View menuRow(Context c, String title, String sub, String action, int color,
            View.OnClickListener go) {
        LinearLayout r = Ui.row(c);
        r.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
        LinearLayout mid = Ui.col(c);
        mid.addView(Ui.text(c, title, 15, Ui.TEXT, Ui.W_SEMI));
        LinearLayout.LayoutParams sp = Ui.fill();
        sp.topMargin = Ui.dp(c, 2);
        mid.addView(Ui.text(c, sub, 13, Ui.SUB, Ui.W_REGULAR), sp);
        LinearLayout.LayoutParams mp = Ui.weight();
        mp.rightMargin = Ui.dp(c, 12);
        r.addView(mid, mp);
        r.addView(Ui.text(c, action, 14, color, Ui.W_SEMI));
        r.setOnClickListener(go);
        return r;
    }

    // ------------------------------------------------------------------ Search

    private static String query = "";

    static void search(final CodexNav nav, final Sim sim, LinearLayout page) {
        final Context c = nav.context();
        Facts.noteFaces(sim);
        Ui.add(page, Ui.backTitle(c, "Search", new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goBack(); }
        }), 16, true);
        final EditText box = new EditText(c);
        box.setSingleLine(true);
        box.setHint("A name, a place, or a word like \"fever\"");
        box.setHintTextColor(Ui.SUB);
        box.setTextColor(Ui.TEXT);
        box.setTextSize(16);
        box.setBackground(Ui.round(Ui.CARD, 16, c));
        box.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
        box.setText(query);
        box.setSelection(query.length());
        Ui.add(page, box, 16, true);
        final LinearLayout results = Ui.col(c);
        page.addView(results, Ui.fill());
        fill(nav, sim, results);
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                results.removeAllViews();
                fill(nav, sim, results);
            }
        });
        page.addView(Ui.space(c, 1, 16));
    }

    private static void fill(final CodexNav nav, Sim sim, LinearLayout out) {
        Context c = nav.context();
        String q = query.trim().toLowerCase();
        if (q.length() < 2) {
            Ui.add(out, Ui.text(c, "Type at least two letters.", 14, Ui.SUB, Ui.W_REGULAR), 16, true);
            return;
        }
        // People
        List<Person> people = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.fullName().toLowerCase().contains(q)
                    || (p.background != null && p.background.toLowerCase().contains(q))) people.add(p);
        }
        if (!people.isEmpty()) {
            Ui.add(out, Ui.text(c, "People", 16, Ui.SUB, Ui.W_SEMI), 20, true);
            LinearLayout card = Ui.card(c, 20, 0);
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
            for (final Person p : people) {
                LinearLayout r = Ui.row(c);
                r.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
                r.addView(Ui.face(c, nav.portraitFor(p.fullName()), p.firstName, 40, 0, !p.alive));
                LinearLayout mid = Ui.col(c);
                mid.addView(Ui.text(c, p.fullName(), 15, Ui.TEXT, Ui.W_SEMI));
                mid.addView(Ui.text(c, (String) Facts.status(sim, p)[0], 13, Ui.SUB, Ui.W_REGULAR));
                LinearLayout.LayoutParams mp = Ui.weight();
                mp.leftMargin = Ui.dp(c, 12);
                r.addView(mid, mp);
                r.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { nav.go(CodexNav.PAGE_PERSON, p.id); }
                });
                card.addView(r);
            }
            Ui.add(out, card, 10, true);
        }
        // Places
        List<Types.Place> places = new ArrayList<>();
        for (Types.Place pl : Types.Place.values()) {
            if (sim.island.isDiscovered(pl) && Facts.place(pl).toLowerCase().contains(q)) places.add(pl);
        }
        if (!places.isEmpty()) {
            Ui.add(out, Ui.text(c, "Places", 16, Ui.SUB, Ui.W_SEMI), 20, true);
            LinearLayout card = Ui.card(c, 20, 0);
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
            for (final Types.Place pl : places) {
                TextView t = Ui.text(c, Facts.place(pl), 15, Ui.TEXT, Ui.W_SEMI);
                t.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
                t.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { nav.goPlace(pl); }
                });
                card.addView(t);
            }
            Ui.add(out, card, 10, true);
        }
        // Events, newest first
        List<EventLog.Entry> all = sim.log.since(0);
        List<EventLog.Entry> hits = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && hits.size() < 40; i--) {
            EventLog.Entry e = all.get(i);
            if (EventLog.DAILY.equals(e.category)) continue;
            if (e.text.toLowerCase().contains(q)) hits.add(e);
        }
        if (!hits.isEmpty()) {
            Ui.add(out, Ui.text(c, hits.size() >= 40 ? "Events (newest 40)" : "Events", 16, Ui.SUB, Ui.W_SEMI), 20, true);
            LinearLayout card = Ui.card(c, 20, 0);
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 4));
            for (int i = 0; i < hits.size(); i++) {
                EventLog.Entry e = hits.get(i);
                LinearLayout r = Ui.col(c);
                r.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
                r.addView(Ui.text(c, "Day " + (Facts.day(e.minute) + 1) + " · " + Facts.clock(sim, e.minute),
                        12, Ui.SUB, Ui.W_SEMI));
                LinearLayout.LayoutParams tp = Ui.fill();
                tp.topMargin = Ui.dp(c, 2);
                r.addView(Ui.lines(Ui.text(c, e.text, 15, Ui.TEXT, Ui.W_REGULAR), 4), tp);
                card.addView(r);
                if (i < hits.size() - 1) card.addView(rule(c));
            }
            Ui.add(out, card, 10, true);
        }
        if (people.isEmpty() && places.isEmpty() && hits.isEmpty()) {
            Ui.add(out, Ui.text(c, "Nothing found for “" + query.trim() + "”.", 14, Ui.SUB, Ui.W_REGULAR), 16, true);
        }
    }
}

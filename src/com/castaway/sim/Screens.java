package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Aliveness;
import com.castaway.sim.engine.BodyCondition;
import com.castaway.sim.engine.Calendar;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Ocean;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Realism;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Thought;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.Units;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The v2.0 screens: Today, People, one person, Island, History.
 * Each one fills the page column from the live sim and never changes it.
 */
final class Screens {
    private Screens() {}

    /** People tab filter: 0 everyone, 1 needs care, 2 households. */
    private static int peopleFilter = 0;
    /** History tab: false = key moments, true = everything. */
    private static boolean historyAll = false;
    /** Real time the user last left the app (0 = nothing to catch up on). */
    static long catchUpFromMs = 0;
    /** Days opened up in History's summary view. */
    private static final java.util.Set<Long> openDays = new java.util.HashSet<>();

    /** The island minute the user last saw, or -1. */
    private static long seenUpTo(Sim sim) {
        if (catchUpFromMs <= 0) return -1;
        long gone = Math.max(0, System.currentTimeMillis() - catchUpFromMs) / sim.wallMsPerMinute();
        return Math.max(0, sim.elapsedMinutes - Math.min(gone, 60L * Sim.DAY_MINUTES));
    }
    /** How far back History reaches; grows with "Show earlier days". */
    private static int historyPages = 1;

    private static View.OnClickListener go(final CodexNav nav, final int kind, final int id) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) { nav.go(kind, id); }
        };
    }

    // ================================================================ Today

    static void today(final CodexNav nav, Sim sim, LinearLayout page, String awaySummary) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        long now = sim.elapsedMinutes;
        List<Person> here = new ArrayList<>();
        List<Person> awake = new ArrayList<>();
        int grieving = 0;
        for (Person p : sim.people) {
            if (!Facts.present(p)) continue;
            here.add(p);
            if (!Facts.asleep(p) && p.ageYears >= 1) awake.add(p);
            if (Facts.mourned(sim, p) != null) grieving++;
        }
        int asleep = 0;
        for (Person p : here) if (Facts.asleep(p)) asleep++;

        // Header
        LinearLayout head = Ui.row(c);
        LinearLayout titles = Ui.col(c);
        TextView day = Ui.text(c, "Day " + (Facts.today(sim) + 1), 26, Ui.TEXT, Ui.W_BOLD);
        titles.addView(day);
        LinearLayout.LayoutParams sp = Ui.wrap();
        sp.topMargin = Ui.dp(c, 2);
        titles.addView(Ui.lines(Ui.text(c, "Year " + Calendar.yearOf(sim) + " · " + Facts.clock(sim, now) + " · "
                + Units.temp(sim.island.tempC) + ", " + Facts.weather(sim), 14, Ui.SUB, Ui.W_REGULAR), 1), sp);
        head.addView(titles, Ui.weight());
        // How fast the island is running, the way a sync light would say it.
        LinearLayout pace = Ui.row(c);
        android.graphics.drawable.GradientDrawable pb = Ui.round(0x00000000, 16, c);
        pb.setCornerRadius(Ui.dp(c, 16));
        pb.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.LINE);
        pace.setBackground(pb);
        pace.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6));
        View dot = new View(c);
        android.graphics.drawable.GradientDrawable dg = new android.graphics.drawable.GradientDrawable();
        dg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dg.setColor(sim.timeScale > 1 ? Ui.AMBER : Ui.GREEN);
        dot.setBackground(dg);
        pace.addView(dot, Ui.lp(Ui.dp(c, 9), Ui.dp(c, 9)));
        LinearLayout.LayoutParams pl = Ui.wrap();
        pl.leftMargin = Ui.dp(c, 7);
        pace.addView(Ui.text(c, sim.timeScale > 1 ? sim.timeScale + "\u00d7 speed" : "Real time", 14, Ui.SUB, Ui.W_SEMI), pl);
        head.addView(pace);
        head.addView(Ui.iconButton(c, 'o', 0x00000000, go(nav, CodexNav.PAGE_SEARCH, 0)),
                Ui.lp(Ui.dp(c, 44), Ui.dp(c, 44)));
        Ui.add(page, head, 12, true);

        // Hero picture of camp
        FrameLayout hero = new FrameLayout(c);
        Bitmap beach = sim.island.storm ? null : nav.placeImage(Types.Place.BEACH);
        if (beach == null) beach = nav.islandImage();
        if (beach == null) beach = nav.placeImage(Types.Place.BEACH);
        View pic = beach != null ? Ui.picture(c, beach, 0, false) : new View(c);
        if (beach == null) pic.setBackgroundColor(Ui.CARD);
        hero.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 124)));
        LinearLayout tags = Ui.row(c);
        tags.addView(tag(c, here.size() + " on the island", Ui.TEXT));
        if (asleep > 0) {
            LinearLayout.LayoutParams tp = Ui.wrap();
            tp.leftMargin = Ui.dp(c, 8);
            tags.addView(tag(c, asleep + " asleep", Ui.SUB), tp);
        }
        FrameLayout.LayoutParams tagsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagsLp.gravity = Gravity.BOTTOM | Gravity.START;
        tagsLp.leftMargin = Ui.dp(c, Ui.EDGE);
        tagsLp.bottomMargin = Ui.dp(c, 10);
        hero.addView(tags, tagsLp);
        TextView campMark = Ui.chip(c, "Camp", Ui.CORAL, Ui.CORAL_BG);
        FrameLayout.LayoutParams cmLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cmLp.gravity = Gravity.BOTTOM | Gravity.END;
        cmLp.rightMargin = Ui.dp(c, Ui.EDGE);
        cmLp.bottomMargin = Ui.dp(c, 10);
        hero.addView(campMark, cmLp);
        Ui.add(page, hero, 12, false);

        // Camp figures
        Ui.add(page, campGauges(c, sim, here.size()), 12, true);

        // Catch-up: what happened since the user last looked
        long seen = seenUpTo(sim);
        if (seen >= 0 && now - seen >= 180) {
            long t0 = android.os.SystemClock.uptimeMillis();
            Ui.add(page, catchUp(nav, sim, seen), 22, true);
            long ms = android.os.SystemClock.uptimeMillis() - t0;
            if (ms > 80) android.util.Log.i("MainActivity", "slow catch-up card: " + ms + " ms");
        }

        // Awake now
        LinearLayout h1 = Ui.heading(c, awake.isEmpty() ? "Everyone is asleep" : "Awake now", "Everyone",
                go(nav, CodexNav.PAGE_ROSTER, 0));
        Ui.add(page, h1, 22, true);
        if (!awake.isEmpty()) {
            LinearLayout table = Ui.col(c);
            int shown = Math.min(awake.size(), 6);
            for (int k = 0; k < shown; k++) {
                Person p = awake.get(k);
                boolean grief = Facts.mourned(sim, p) != null;
                View lead = Ui.face(c, nav.portraitFor(p.fullName()), p.firstName, 40, grief ? Ui.VIOLET : 0, false);
                Object[] st = Facts.status(sim, p);
                String doing = Facts.doing(p);
                boolean plain = "Taking a moment".equals(doing) || "Resting".equals(doing);
                TextView what = Ui.chip(c, doing, plain ? Ui.SUB : Ui.BLUE, plain ? Ui.RAISED : Ui.BLUE_BG);
                if (st != null && st[0] instanceof String && st[1] instanceof Integer && st[2] instanceof Integer
                        && ((Integer) st[1]) != Ui.SUB) {
                    what = Ui.chip(c, (String) st[0], (Integer) st[1], (Integer) st[2]);
                }
                LinearLayout row = Ui.tableRow(c, lead, p.firstName, Facts.at(p) + (what.getText().toString().equals(doing) ? "" : " · " + doing.toLowerCase()), what, true);
                row.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, p.id));
                table.addView(row);
            }
            if (awake.size() > shown) {
                LinearLayout more = Ui.tableRow(c, null, (awake.size() - shown) + " more awake", null,
                        Ui.text(c, "Everyone", 15, Ui.BLUE, Ui.W_SEMI), true);
                more.setOnClickListener(go(nav, CodexNav.PAGE_ROSTER, 0));
                table.addView(more);
            }
            table.addView(Ui.rule(c, false));
            LinearLayout.LayoutParams hp = Ui.fill();
            hp.topMargin = Ui.dp(c, 6);
            page.addView(table, hp);
        }

        // The one big thing: a death or a birth in the last few days
        EventLog.Entry big = null;
        List<EventLog.Entry> recent = sim.log.since(Math.max(0, now - 5L * Sim.DAY_MINUTES));
        for (int i = recent.size() - 1; i >= 0; i--) {
            String cat = recent.get(i).category;
            if (EventLog.DEATH.equals(cat) || EventLog.BIRTH.equals(cat)) { big = recent.get(i); break; }
        }
        if (big != null) Ui.add(page, bigCard(c, nav, sim, big, grieving), 22, true);

        // Today
        long dayStart = now - sim.minuteOfDay();   // the island's midnight
        List<EventLog.Entry> feed = varied(sim, Facts.highlights(sim, dayStart, 60, 35, -1), 6);
        // "Today" means the island's today. Early in the day, with little to
        // show yet, the heading says so and yesterday fills the gap.
        boolean sinceYesterday = feed.size() < 3;
        if (sinceYesterday) feed = varied(sim, Facts.highlights(sim, now - Sim.DAY_MINUTES, 60, 25, -1), 6);
        Ui.add(page, Ui.heading(c, feed.isEmpty() ? "A quiet day so far" : sinceYesterday ? "Since yesterday" : "Today", "History",
                go(nav, CodexNav.PAGE_LOG, 0)), 22, true);
        if (!feed.isEmpty()) {
            LinearLayout list = Ui.card(c, 20, 0);
            list.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 4));
            List<Facts.Row> rows = Facts.merged(sim, feed);
            for (int i = 0; i < rows.size(); i++) {
                list.addView(Facts.feedRow(c, sim, rows.get(i), i == rows.size() - 1));
            }
            Ui.add(page, list, 12, true);
        }
        EventLog.Entry talk = Facts.lastTalk(sim, now - Sim.DAY_MINUTES, null);
        if (talk != null) Ui.add(page, Facts.talkCard(c, nav, sim, talk, null), 12, true);
        page.addView(Ui.space(c, 1, 16));
    }

    /** Keeps a feed from being all one kind of news: at most two per category. */
    private static List<EventLog.Entry> varied(Sim sim, List<EventLog.Entry> in, int max) {
        List<EventLog.Entry> out = new ArrayList<>();
        java.util.Map<String, Integer> seen = new java.util.HashMap<>();
        int lines = 0;
        java.util.Set<String> shapes = new java.util.HashSet<>();
        for (EventLog.Entry e : in) {
            String shape = e.category + e.text.replaceAll("[A-Z][a-z]+", "#");
            if (shapes.contains(shape)) { out.add(e); continue; } // folds into a line already shown
            if (lines >= max) continue;
            Integer n = seen.get(e.category);
            if (n != null && n >= 2) continue;
            seen.put(e.category, n == null ? 1 : n + 1);
            shapes.add(shape);
            lines++;
            out.add(e);
        }
        return out;
    }

    /** "Since you last looked": the whole gap in one card. */
    private static View catchUp(final CodexNav nav, Sim sim, long seen) {
        Context c = nav.context();
        long now = sim.elapsedMinutes;
        List<EventLog.Entry> all = sim.log.since(seen);
        LinearLayout card = Ui.card(c, 24, 18);
        card.addView(Ui.text(c, "SINCE YOU LAST LOOKED", 12, Ui.CORAL, Ui.W_BOLD));
        long mins = now - seen;
        long days = mins / Sim.DAY_MINUTES;
        String span = days >= 2 ? days + " days passed" : days == 1 ? "A day passed"
                : Math.max(1, mins / 60) + " hours passed";
        LinearLayout.LayoutParams sp = Ui.fill();
        sp.topMargin = Ui.dp(c, 6);
        card.addView(Ui.text(c, span, 26, Ui.TEXT, Ui.W_BOLD), sp);

        // The things that matter most, one line each
        List<EventLog.Entry> big = new ArrayList<>();
        List<String> hurt = new ArrayList<>();
        int fireOut = 0, quiet = 0;
        java.util.Set<Long> stormDays = new java.util.HashSet<>();
        for (EventLog.Entry e : all) {
            int w = Facts.weightOf(e);
            if (w >= 70) big.add(e);
            else if (w >= 65) {
                Person p = Facts.byId(sim, e.personId);
                if (p != null && !hurt.contains(p.firstName)) hurt.add(p.firstName);
            }
            if (Facts.fireWentOut(e)) fireOut++;
            if (EventLog.WEATHER.equals(e.category) && e.text.toLowerCase().contains("storm")) {
                stormDays.add(Facts.day(e.minute));
            }
            if (w >= 25) quiet++;
        }
        java.util.Collections.sort(big, new Comparator<EventLog.Entry>() {
            @Override public int compare(EventLog.Entry a, EventLog.Entry b) {
                int d = Facts.weightOf(b) - Facts.weightOf(a);
                return d != 0 ? d : Long.compare(b.minute, a.minute);
            }
        });
        int died = 0, born = 0;
        for (EventLog.Entry e : big) {
            if (EventLog.DEATH.equals(e.category)) died++;
            else if (EventLog.BIRTH.equals(e.category)) born++;
        }
        int here = 0;
        for (Person p : sim.people) if (Facts.present(p)) here++;
        String tally = (died == 0 ? "Nobody died" : died == 1 ? "One person died" : died + " people died")
                + (born == 0 ? "" : born == 1 ? ", one baby was born" : ", " + born + " babies were born")
                + ". " + here + " on the island now.";
        LinearLayout.LayoutParams tp = Ui.fill();
        tp.topMargin = Ui.dp(c, 4);
        card.addView(Ui.text(c, tally, 15, Ui.SUB, Ui.W_REGULAR), tp);
        List<Facts.Row> rows = Facts.merged(sim, big);
        int shown = Math.min(rows.size(), 5);
        if (shown > 0) {
            LinearLayout list = Ui.col(c);
            for (int i = 0; i < shown; i++) {
                final Facts.Row r = rows.get(i);
                View row = Facts.feedRow(c, sim, r, i == shown - 1);
                if (r.e.personId >= 0) row.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, r.e.personId));
                list.addView(row);
            }
            LinearLayout.LayoutParams lp = Ui.fill();
            lp.topMargin = Ui.dp(c, 4);
            card.addView(list, lp);
        }
        // The rest, in a sentence or two
        List<String> bits = new ArrayList<>();
        if (rows.size() > shown) bits.add((rows.size() - shown) + " more big moments in History");
        if (!hurt.isEmpty()) bits.add("Hurt or ill: " + Facts.join(hurt));
        if (fireOut > 0) bits.add("The fire went out " + (fireOut == 1 ? "once" : fireOut + " times"));
        if (!stormDays.isEmpty()) bits.add(stormDays.size() == 1 ? "One stormy day" : stormDays.size() + " stormy days");
        if (shown == 0 && bits.isEmpty()) bits.add("Nothing big happened. Ordinary days");
        for (String b : bits) {
            LinearLayout.LayoutParams bp = Ui.fill();
            bp.topMargin = Ui.dp(c, 8);
            card.addView(Ui.text(c, b + ".", 14, Ui.SUB, Ui.W_REGULAR), bp);
        }
        LinearLayout buttons = Ui.row(c);
        buttons.addView(Ui.button(c, "Day by day", go(nav, CodexNav.PAGE_LOG, 0)), Ui.weight());
        buttons.addView(Ui.space(c, 10, 1));
        TextView done = Ui.button(c, "Got it", new View.OnClickListener() {
            @Override public void onClick(View v) { catchUpFromMs = 0; nav.refresh(); }
        });
        done.setTextColor(Ui.BLUE);
        buttons.addView(done, Ui.weight());
        LinearLayout.LayoutParams bp = Ui.fill();
        bp.topMargin = Ui.dp(c, 14);
        card.addView(buttons, bp);
        return card;
    }

    private static TextView tag(Context c, String s, int color) {
        TextView t = Ui.text(c, s, 13, color, Ui.W_SEMI);
        t.setBackground(Ui.round(Ui.BG, 4, c));
        t.setPadding(Ui.dp(c, 8), Ui.dp(c, 2), Ui.dp(c, 8), Ui.dp(c, 3));
        return t;
    }

    /** {fraction, colour, word} for fire, food and water. */
    private static Object[] fireState(Sim sim) {
        if (!sim.island.fireLit) return new Object[]{0f, Ui.RED, "Out"};
        double f = sim.island.fireFuel;
        if (f >= 70) return new Object[]{(float) Math.min(1, f / 120.0), Ui.GREEN, "Strong"};
        if (f >= 40) return new Object[]{(float) (f / 120.0), Ui.GREEN, "Steady"};
        return new Object[]{(float) Math.max(0.08, f / 120.0), Ui.AMBER, "Low"};
    }

    private static Object[] foodState(Sim sim, int people) {
        double meals = sim.island.totalMeals(sim.elapsedMinutes);
        double per = meals / Math.max(1, people);
        float frac = (float) Math.min(1, per / 3.0);
        if (meals < 1) return new Object[]{0f, Ui.RED, "None"};
        if (per >= 2) return new Object[]{frac, Ui.GREEN, "Plenty"};
        if (per >= 0.8) return new Object[]{frac, Ui.AMBER, "Tight"};
        return new Object[]{Math.max(0.06f, frac), Ui.RED, "Nearly out"};
    }

    private static Object[] waterState(Sim sim, int people) {
        double litres = sim.island.storedWaterLitres(sim.elapsedMinutes);
        double per = litres / Math.max(1, people);
        float frac = (float) Math.min(1, per / 3.0);
        if (litres < 0.5) return new Object[]{0f, Ui.RED, "None stored"};
        if (per >= 2) return new Object[]{frac, Ui.GREEN, "Plenty"};
        if (per >= 0.8) return new Object[]{frac, Ui.AMBER, "Low"};
        return new Object[]{Math.max(0.06f, frac), Ui.RED, "Nearly out"};
    }

    private static String gallonsNumber(Sim sim) {
        return Units.gallonsWhole(sim.island.storedWaterLitres(sim.elapsedMinutes)).replaceAll("[^0-9.<]", "");
    }

    private static LinearLayout campGauges(Context c, Sim sim, int people) {
        Object[] f = fireState(sim), m = foodState(sim, people), w = waterState(sim, people);
        boolean shelter = sim.island.hasShelter();
        String gal = gallonsNumber(sim);
        List<View> cells = new ArrayList<>();
        cells.add(Ui.gauge(c, (Float) f[0], (Integer) f[1], null, Ui.ICON_FIRE, "Fire", (String) f[2]));
        cells.add(Ui.gauge(c, (Float) m[0], (Integer) m[1],
                String.valueOf((int) sim.island.totalMeals(sim.elapsedMinutes)), Ui.ICON_NONE, "Meals", (String) m[2]));
        cells.add(Ui.gauge(c, (Float) w[0], (Integer) w[1], (gal.isEmpty() ? "0" : gal) + " gal", Ui.ICON_NONE,
                "Water", null));
        cells.add(Ui.gauge(c, shelter ? 1f : 0f, shelter ? Ui.GREEN : Ui.RED, null, Ui.ICON_HOME, "Shelter",
                shelter ? "Up" : "None"));
        return Ui.strip(c, cells);
    }

    private static View bigCard(Context c, CodexNav nav, Sim sim, EventLog.Entry e, int grieving) {
        boolean death = EventLog.DEATH.equals(e.category);
        LinearLayout card = Ui.card(c, 24, 0);
        Bitmap img = nav.eventImage(e);
        if (img != null) {
            card.addView(Ui.picture(c, img, 0, false),
                    Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 150)));
        }
        LinearLayout body = Ui.col(c);
        int pad = Ui.dp(c, 16);
        body.setPadding(pad, pad, pad, pad);
        long days = Facts.today(sim) - Facts.day(e.minute);
        String when = days <= 0 ? "Today" : days == 1 ? "Yesterday" : days + " days ago";
        body.addView(Ui.chip(c, when, death ? Ui.VIOLET_TEXT : Ui.GREEN, death ? Ui.VIOLET_BG : Ui.GREEN_BG), Ui.wrap());
        Person who = Facts.byId(sim, e.personId);
        String title = who == null ? (death ? "A death" : "A birth")
                : death ? who.firstName + " died" : who.motherId >= 0 ? who.firstName + " was born" : who.firstName + " gave birth";
        LinearLayout.LayoutParams tp = Ui.fill();
        tp.topMargin = Ui.dp(c, 10);
        body.addView(Ui.text(c, title, 20, Ui.TEXT, Ui.W_BOLD), tp);
        LinearLayout.LayoutParams dp = Ui.fill();
        dp.topMargin = Ui.dp(c, 6);
        body.addView(Ui.lines(Ui.text(c, e.text, 15, Ui.SUB, Ui.W_REGULAR), 3), dp);
        if (who != null) {
            LinearLayout foot = Ui.row(c);
            foot.addView(Ui.face(c, nav.portraitFor(who.fullName()), who.firstName, 32, 0, death));
            String note = death ? (grieving > 0 ? grieving + (grieving == 1 ? " person grieving" : " people grieving") : "")
                    : "Open " + who.firstName + "'s page";
            LinearLayout.LayoutParams np = Ui.wrap();
            np.leftMargin = Ui.dp(c, 10);
            foot.addView(Ui.text(c, note, 13, Ui.SUB, Ui.W_REGULAR), np);
            LinearLayout.LayoutParams fp = Ui.fill();
            fp.topMargin = Ui.dp(c, 12);
            body.addView(foot, fp);
            card.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, who.id));
        }
        card.addView(body);
        return card;
    }

    // =============================================================== People

    static void people(final CodexNav nav, Sim sim, LinearLayout page) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        int alive = 0, lost = 0;
        for (Person p : sim.people) { if (Facts.present(p)) alive++; else if (!p.alive) lost++; }
        Ui.add(page, Ui.title(c, "People", alive + " alive" + (lost > 0 ? " · " + lost + " lost" : "")), 16, true);

        LinearLayout seg = Ui.row(c);
        String[] names = {"Everyone", "Needs care", "Households"};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            boolean on = peopleFilter == i;
            TextView t = Ui.text(c, names[i], 15, on ? Ui.CARD : Ui.SUB, Ui.W_SEMI);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Ui.dp(c, 36));
            t.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setCornerRadius(Ui.dp(c, 18));
            pill.setColor(on ? Ui.TEXT : Ui.CARD);
            pill.setStroke(Math.max(1, Ui.dp(c, 1)), on ? Ui.TEXT : Ui.LINE);
            t.setBackground(pill);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { peopleFilter = index; nav.refresh(); }
            });
            LinearLayout.LayoutParams gp = Ui.wrap();
            gp.rightMargin = Ui.dp(c, 6);
            seg.addView(t, gp);
        }
        Ui.add(page, seg, 12, true);

        // Who has news since the user last looked (a coral dot by the name)
        newsFor = null;
        long seen = seenUpTo(sim);
        if (seen >= 0) {
            newsFor = new java.util.HashSet<>();
            for (EventLog.Entry e : sim.log.since(seen)) {
                if (e.personId >= 0 && Facts.weightOf(e) >= 65) newsFor.add(e.personId);
            }
            if (!newsFor.isEmpty()) {
                Ui.add(page, Ui.text(c, "A dot marks people with news since you last looked.", 13, Ui.SUB,
                        Ui.W_REGULAR), 12, true);
            }
        }
        List<Person> list = new ArrayList<>();
        for (Person p : sim.people) {
            if (peopleFilter == 1 && !Facts.needsCare(sim, p)) continue;
            if (peopleFilter == 2 && !Facts.present(p)) continue;
            list.add(p);
        }
        if (peopleFilter == 2) {
            households(nav, sim, page, list);
        } else {
            Collections.sort(list, new Comparator<Person>() {
                @Override public int compare(Person a, Person b) {
                    int ra = Facts.present(a) ? 0 : a.alive ? 1 : 2, rb = Facts.present(b) ? 0 : b.alive ? 1 : 2;
                    return ra != rb ? ra - rb : a.id - b.id;
                }
            });
            if (list.isEmpty()) {
                Ui.add(page, Ui.text(c, "Nobody needs looking after right now.", 15, Ui.SUB, Ui.W_REGULAR), 24, true);
            }
            grid(nav, sim, page, list, 18);
        }
        page.addView(Ui.space(c, 1, 16));
    }

    private static java.util.Set<Integer> newsFor;

    private static void households(CodexNav nav, Sim sim, LinearLayout page, List<Person> present) {
        Context c = nav.context();
        List<Person> left = new ArrayList<>(present);
        while (!left.isEmpty()) {
            Person head = left.get(0);
            // A household starts from an adult where possible.
            for (Person p : left) if (p.ageYears >= 15) { head = p; break; }
            List<Person> home = new ArrayList<>();
            home.add(head);
            Person partner = Facts.byId(sim, head.partnerId);
            if (partner != null && left.contains(partner)) home.add(partner);
            for (Person p : left) {
                if (home.contains(p) || p.ageYears >= 15) continue;
                for (Person adult : new ArrayList<>(home)) {
                    if (p.motherId == adult.id || p.fatherId == adult.id) { home.add(p); break; }
                }
            }
            left.removeAll(home);
            String label = home.size() == 1 ? head.firstName + ", on " + (head.female ? "her" : "his") + " own"
                    : home.size() == 2 ? home.get(0).firstName + " and " + home.get(1).firstName
                    : home.get(0).firstName + (partner != null && home.contains(partner) ? " and " + partner.firstName : "")
                            + "'s family";
            Ui.add(page, Ui.text(c, label, 15, Ui.SUB, Ui.W_SEMI), 20, true);
            grid(nav, sim, page, home, 10);
        }
    }

    private static void grid(CodexNav nav, Sim sim, LinearLayout page, List<Person> list, int firstGapDp) {
        Context c = nav.context();
        for (int i = 0; i < list.size(); i += 2) {
            LinearLayout r = Ui.row(c);
            r.setGravity(Gravity.TOP);
            r.addView(personCard(nav, sim, list.get(i)), Ui.weight());
            r.addView(Ui.space(c, 12, 1));
            if (i + 1 < list.size()) r.addView(personCard(nav, sim, list.get(i + 1)), Ui.weight());
            else r.addView(new View(c), Ui.weight());
            Ui.add(page, r, i == 0 ? firstGapDp : 12, true);
        }
    }

    private static View personCard(CodexNav nav, Sim sim, Person p) {
        Context c = nav.context();
        boolean gone = !Facts.present(p);
        LinearLayout card = Ui.card(c, 20, 0);
        FrameLayout box = Ui.ratioBox(c, 1f);
        Bitmap bmp = nav.portraitFor(p.fullName());
        View pic = bmp != null ? Ui.picture(c, bmp, 0, gone) : Ui.initial(c, p.firstName, 44, 0);
        if (bmp == null && gone) pic.setAlpha(0.5f);
        box.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(box, Ui.fill());
        LinearLayout body = Ui.col(c);
        body.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 12));
        LinearLayout nameRow = Ui.row(c);
        nameRow.addView(Ui.lines(Ui.text(c, p.firstName, 15, gone ? Ui.SUB : Ui.TEXT, Ui.W_BOLD), 1));
        LinearLayout.LayoutParams ap = Ui.wrap();
        ap.leftMargin = Ui.dp(c, 6);
        nameRow.addView(Ui.text(c, Facts.age(p), 15, Ui.SUB, Ui.W_REGULAR), ap);
        if (newsFor != null && newsFor.contains(p.id)) {
            View dot = new View(c);
            dot.setBackground(Ui.round(Ui.CORAL, 5, c));
            LinearLayout.LayoutParams dp = Ui.lp(Ui.dp(c, 9), Ui.dp(c, 9));
            dp.leftMargin = Ui.dp(c, 8);
            nameRow.addView(dot, dp);
        }
        body.addView(nameRow);
        Object[] st = Facts.status(sim, p);
        LinearLayout.LayoutParams cp = Ui.wrap();
        cp.topMargin = Ui.dp(c, 6);
        body.addView(Ui.chip(c, (String) st[0], (Integer) st[1], (Integer) st[2]), cp);
        card.addView(body);
        card.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, p.id));
        return card;
    }

    // =============================================================== Person

    static void person(final CodexNav nav, Sim sim, LinearLayout page, int id) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        final Person p = Facts.byId(sim, id);
        if (p == null) {
            Ui.add(page, Ui.text(c, "That person is not on the island.", 15, Ui.SUB, Ui.W_REGULAR), 40, true);
            return;
        }
        long now = sim.elapsedMinutes;
        boolean here = Facts.present(p);
        String their = p.female ? "Her" : "His";

        // Portrait
        FrameLayout hero = new FrameLayout(c);
        Bitmap bmp = nav.portraitFor(p.fullName());
        View pic = bmp != null ? Ui.picture(c, bmp, 0, !here) : Ui.initial(c, p.firstName, 96, 0);
        hero.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, bmp != null ? 240 : 160)));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44));
        bp.leftMargin = Ui.dp(c, 16);
        bp.topMargin = Ui.dp(c, 16);
        hero.addView(Ui.iconButton(c, '<', Ui.BG, new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goBack(); }
        }), bp);
        page.addView(hero, Ui.fill());

        // Name and tags
        TextView name = Ui.text(c, p.fullName(), 26, Ui.TEXT, Ui.W_BOLD);
        Ui.add(page, name, 14, true);
        String origin = p.motherId >= 0 ? "born on the island" : p.id < 10 ? "here since day 1" : "came later";
        String line = Facts.age(p) + (p.ageYears < 1 ? " old" : "")
                + (p.background != null && !p.background.isEmpty() && p.motherId < 0 ? " · " + p.background : "")
                + " · " + origin;
        Ui.add(page, Ui.text(c, line, 15, Ui.SUB, Ui.W_REGULAR), 8, true);

        List<View> chips = new ArrayList<>();
        if (!p.alive) chips.add(bigChip(c, "Died day " + (Facts.day(p.deathMinute) + 1), Ui.SUB, Ui.RAISED));
        else if (p.departed) chips.add(bigChip(c, "Left the island", Ui.SUB, Ui.RAISED));
        if (here) {
            Person m = Facts.mourned(sim, p);
            if (m != null) chips.add(bigChip(c, "Grieving " + m.firstName, Ui.VIOLET_TEXT, Ui.VIOLET_BG));
            if (p.pregnant && p.alive) chips.add(bigChip(c, "Expecting", Ui.GREEN, Ui.GREEN_BG));
            int shown = 0;
            for (BodyCondition bc : p.body.conditions) {
                if (shown >= 2) break;
                BodyCondition worst = Facts.worst(p);
                if (bc != worst && (bc.severity < 30 || bc.type == Types.ConditionType.GRIEF
                        || com.castaway.sim.engine.WoundCare.isInsectBite(bc))) continue;
                boolean bad = bc.severity >= 60;
                chips.add(bigChip(c, Facts.conditionName(bc), bad ? Ui.RED : Ui.AMBER, bad ? Ui.RED_BG : Ui.AMBER_BG));
                shown++;
            }
        }
        Person partner = Facts.byId(sim, p.partnerId);
        if (partner != null && partner.alive) chips.add(bigChip(c, "With " + partner.firstName, Ui.TEXT, Ui.RAISED));
        for (Person k : sim.people) {
            if (chips.size() >= 5) break;
            if ((k.motherId == p.id || k.fatherId == p.id) && k.alive && k.ageYears < 15) {
                chips.add(bigChip(c, k.firstName + "'s " + (p.female ? "mum" : "dad"), Ui.TEXT, Ui.RAISED));
            }
        }
        if (!chips.isEmpty()) Ui.add(page, flow(c, chips), 10, true);

        if (!p.alive && p.deathNote != null && !p.deathNote.isEmpty()) {
            LinearLayout card = Ui.card(c, 24, 16);
            card.addView(Ui.text(c, "HOW IT ENDED", 12, Ui.VIOLET_TEXT, Ui.W_BOLD));
            LinearLayout.LayoutParams np = Ui.fill();
            np.topMargin = Ui.dp(c, 6);
            card.addView(Ui.text(c, p.deathNote, 15, Ui.SUB, Ui.W_REGULAR), np);
            Ui.add(page, card, 20, true);
        }

        if (here) {
            // Now
            LinearLayout nowCard = Ui.card(c, 24, 16);
            nowCard.addView(Ui.text(c, "NOW", 12, Ui.CORAL, Ui.W_BOLD));
            LinearLayout.LayoutParams t1 = Ui.fill();
            t1.topMargin = Ui.dp(c, 6);
            String doing = Facts.doing(p);
            String where = Facts.at(p);
            nowCard.addView(Ui.text(c, where.equals("At the fire") && doing.contains("fire") ? doing
                    : doing + " · " + where.toLowerCase(), 18, Ui.TEXT, Ui.W_BOLD), t1);
            Thought th = p.ageYears >= 4 ? Aliveness.latestThought(p) : null;
            if (th != null && th.text != null && !th.text.isEmpty()) {
                LinearLayout.LayoutParams t2 = Ui.fill();
                t2.topMargin = Ui.dp(c, 6);
                nowCard.addView(Ui.lines(Ui.text(c, "“" + th.text + "”", 15, Ui.SUB, Ui.W_REGULAR), 4), t2);
            }
            Ui.add(page, nowCard, 20, true);

            // Body, as bars with their figures
            LinearLayout g = Ui.card(c, Ui.CORNER, 0);
            g.setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
            double[] v = {p.body.overallHealth(), p.body.hunger, p.body.thirst, p.body.energy};
            String[] n = {"Health", "Fed", "Water", "Energy"};
            for (int i = 0; i < 4; i++) {
                int val = (int) Math.max(0, Math.min(100, Math.round(v[i])));
                if (i > 0) g.addView(Ui.rule(c, false));
                g.addView(Ui.bar(c, n[i], val, Ui.level(val)));
            }
            Ui.add(page, g, 12, true);
        }

        // Their people
        List<Object[]> ties = ties(sim, p);
        if (!ties.isEmpty()) {
            Ui.add(page, Ui.text(c, their + " people", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
            LinearLayout table = Ui.col(c);
            for (Object[] t : ties) {
                Person o = (Person) t[0];
                View lead = Ui.face(c, nav.portraitFor(o.fullName()), o.firstName, 40, 0, !o.alive);
                String sub = (String) t[1] + (!o.alive ? " \u00b7 died day " + (Facts.day(o.deathMinute) + 1)
                        : o.departed ? " \u00b7 left the island" : o.motherId >= 0 ? " \u00b7 born on the island" : "");
                LinearLayout row = Ui.tableRow(c, lead, o.firstName, sub,
                        Ui.text(c, "\u203a", 20, Ui.SUB, Ui.W_REGULAR), true);
                row.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, o.id));
                table.addView(row);
            }
            table.addView(Ui.rule(c, false));
            LinearLayout.LayoutParams hp = Ui.fill();
            hp.topMargin = Ui.dp(c, 6);
            page.addView(table, hp);
        }

        // Their day
        if (here) {
            List<EventLog.Entry> all = sim.log.since(Math.max(0, now - Sim.DAY_MINUTES));
            List<EventLog.Entry> mine = new ArrayList<>();
            for (int i = all.size() - 1; i >= 0 && mine.size() < 5; i--) {
                EventLog.Entry e = all.get(i);
                String cat = e.category;
                if (EventLog.THOUGHT.equals(cat) || EventLog.DREAM.equals(cat) || EventLog.DIALOGUE.equals(cat)
                        || EventLog.DAILY.equals(cat)) continue;
                if (e.personId != p.id && !e.text.contains(p.firstName)) continue;
                if (e.text.contains("insect")) continue;
                mine.add(e);
            }
            if (!mine.isEmpty()) {
                Ui.add(page, Ui.text(c, their + " day", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
                LinearLayout list = Ui.card(c, 20, 0);
                list.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 4));
                for (int i = 0; i < mine.size(); i++) {
                    EventLog.Entry e = mine.get(i);
                    LinearLayout r = Ui.row(c);
                    r.setGravity(Gravity.TOP);
                    r.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
                    r.addView(Ui.text(c, Facts.clock(sim, e.minute), 12, Ui.SUB, Ui.W_REGULAR),
                            Ui.lp(Ui.dp(c, 66), ViewGroup.LayoutParams.WRAP_CONTENT));
                    r.addView(Ui.lines(Ui.text(c, Facts.split(e.text)[0], 15, Ui.TEXT, Ui.W_REGULAR), 3), Ui.weight());
                    list.addView(r);
                    if (i < mine.size() - 1) {
                        View rule = new View(c);
                        rule.setBackgroundColor(Ui.LINE);
                        list.addView(rule, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 1))));
                    }
                }
                Ui.add(page, list, 12, true);
            }
            EventLog.Entry talk = Facts.lastTalk(sim, now - 2L * Sim.DAY_MINUTES, p.firstName);
            if (talk != null) Ui.add(page, Facts.talkCard(c, nav, sim, talk, p.firstName), 12, true);

            // Two numbers
            LinearLayout two = Ui.row(c);
            two.setGravity(Gravity.TOP);
            Map<Integer, Integer> work = null;
            try { work = Realism.contributions(sim); } catch (Exception ignored) { }
            if (work != null && work.containsKey(p.id) && p.ageYears >= 14) {
                int lo = Integer.MAX_VALUE, hi = 0;
                for (int n : work.values()) { lo = Math.min(lo, n); hi = Math.max(hi, n); }
                two.addView(numberTile(c, String.valueOf(work.get(p.id)),
                        "jobs done this week. Camp range " + lo + " to " + hi + "."), Ui.weight());
                two.addView(Ui.space(c, 12, 1));
            }
            if (p.motherId < 0 && p.id < 10) {
                two.addView(numberTile(c, String.valueOf(Facts.today(sim) + 1), "days on the island"), Ui.weight());
            } else {
                two.addView(numberTile(c, Facts.age(p), p.ageYears >= 1 ? "years old" : "old, and counting"), Ui.weight());
            }
            Ui.add(page, two, 20, true);
        }

        LinearLayout buttons = Ui.row(c);
        buttons.addView(Ui.button(c, "Full history", go(nav, CodexNav.PAGE_LOG, p.id + 1)), Ui.weight());
        buttons.addView(Ui.space(c, 12, 1));
        buttons.addView(Ui.button(c, "More detail", go(nav, CodexNav.PAGE_PERSON_DATA, p.id)), Ui.weight());
        Ui.add(page, buttons, 20, true);
        page.addView(Ui.space(c, 1, 16));
    }

    private static TextView bigChip(Context c, String s, int fg, int bg) {
        TextView t = Ui.text(c, s, 13, fg, Ui.W_SEMI);
        t.setBackground(Ui.round(bg, 12, c));
        t.setPadding(Ui.dp(c, 11), Ui.dp(c, 5), Ui.dp(c, 11), Ui.dp(c, 5));
        t.setMaxLines(1);
        return t;
    }

    /** Lays chips out left to right, wrapping onto new lines. */
    private static ViewGroup flow(Context c, List<View> chips) {
        final int gap = Ui.dp(c, 8);
        ViewGroup g = new ViewGroup(c) {
            @Override protected void onMeasure(int wSpec, int hSpec) {
                int width = MeasureSpec.getSize(wSpec), x = 0, y = 0, rowH = 0;
                for (int i = 0; i < getChildCount(); i++) {
                    View ch = getChildAt(i);
                    ch.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    if (x > 0 && x + ch.getMeasuredWidth() > width) { x = 0; y += rowH + gap; rowH = 0; }
                    x += ch.getMeasuredWidth() + gap;
                    rowH = Math.max(rowH, ch.getMeasuredHeight());
                }
                setMeasuredDimension(width, y + rowH);
            }
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                int width = r - l, x = 0, y = 0, rowH = 0;
                for (int i = 0; i < getChildCount(); i++) {
                    View ch = getChildAt(i);
                    if (x > 0 && x + ch.getMeasuredWidth() > width) { x = 0; y += rowH + gap; rowH = 0; }
                    ch.layout(x, y, x + ch.getMeasuredWidth(), y + ch.getMeasuredHeight());
                    x += ch.getMeasuredWidth() + gap;
                    rowH = Math.max(rowH, ch.getMeasuredHeight());
                }
            }
        };
        for (View v : chips) g.addView(v);
        return g;
    }

    private static View numberTile(Context c, String number, String label) {
        LinearLayout t = Ui.card(c, 20, 0);
        t.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
        t.addView(Ui.text(c, number, 28, Ui.TEXT, Ui.W_BOLD));
        LinearLayout.LayoutParams p = Ui.fill();
        p.topMargin = Ui.dp(c, 2);
        t.addView(Ui.text(c, label, 13, Ui.SUB, Ui.W_REGULAR), p);
        return t;
    }

    /** Family first, then whoever this person feels most strongly about. {person, label, colour}. */
    private static List<Object[]> ties(Sim sim, final Person p) {
        List<Object[]> out = new ArrayList<>();
        List<Integer> used = new ArrayList<>();
        Person partner = Facts.byId(sim, p.partnerId);
        if (partner != null) { out.add(new Object[]{partner, "Partner", Ui.CORAL}); used.add(partner.id); }
        for (Person o : sim.people) {
            if (o.id == p.id || used.contains(o.id)) continue;
            if (o.motherId == p.id || o.fatherId == p.id) {
                out.add(new Object[]{o, o.female ? "Daughter" : "Son", Ui.BLUE}); used.add(o.id);
            } else if (p.motherId == o.id) { out.add(new Object[]{o, "Mother", Ui.BLUE}); used.add(o.id);
            } else if (p.fatherId == o.id) { out.add(new Object[]{o, "Father", Ui.BLUE}); used.add(o.id);
            } else if (p.motherId >= 0 && (o.motherId == p.motherId)) {
                out.add(new Object[]{o, o.female ? "Sister" : "Brother", Ui.BLUE}); used.add(o.id);
            }
        }
        if (!p.alive) return out;
        List<Person> others = new ArrayList<>();
        for (Person o : sim.people) {
            if (o.id != p.id && Facts.present(o) && o.ageYears >= 1 && !used.contains(o.id)) others.add(o);
        }
        Collections.sort(others, new Comparator<Person>() {
            @Override public int compare(Person a, Person b) {
                return Double.compare(Math.abs(p.affinityTo(b.id)), Math.abs(p.affinityTo(a.id)));
            }
        });
        for (Person o : others) {
            if (out.size() >= 6) break;
            double a = p.affinityTo(o.id);
            if (a >= 55) out.add(new Object[]{o, "Close", Ui.CORAL});
            else if (a >= 30) out.add(new Object[]{o, "Friend", Ui.GREEN});
            else if (a <= -15) out.add(new Object[]{o, "Tension", Ui.AMBER});
        }
        return out;
    }

    // =============================================================== Island

    static void island(final CodexNav nav, Sim sim, LinearLayout page) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        long now = sim.elapsedMinutes;
        boolean rough = false;
        try { rough = Ocean.isRough(sim); } catch (Exception ignored) { }
        Ui.add(page, Ui.title(c, "Island", Units.temp(sim.island.tempC) + " · " + Facts.weather(sim)
                + (rough ? " · sea rough" : "")), 16, true);

        int[] counts = new int[Types.Place.values().length];
        Person[] one = new Person[counts.length];
        int present = 0;
        for (Person p : sim.people) {
            if (!Facts.present(p)) continue;
            present++;
            counts[p.location.ordinal()]++;
            one[p.location.ordinal()] = p;
        }

        // Map
        Ui.add(page, islandMap(nav, sim, counts), 18, true);

        // Camp
        LinearLayout camp = Ui.card(c, 24, 0);
        FrameLayout top = new FrameLayout(c);
        Bitmap beach = nav.placeImage(Types.Place.BEACH);
        View pic = beach != null ? Ui.picture(c, beach, 0, false) : new View(c);
        top.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 170)));
        TextView campTag = Ui.text(c, "Camp", 13, Ui.BG, Ui.W_BOLD);
        campTag.setBackground(Ui.round(Ui.CORAL, 12, c));
        campTag.setPadding(Ui.dp(c, 11), Ui.dp(c, 5), Ui.dp(c, 11), Ui.dp(c, 5));
        FrameLayout.LayoutParams ctp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ctp.leftMargin = Ui.dp(c, 12);
        ctp.topMargin = Ui.dp(c, 12);
        top.addView(campTag, ctp);
        camp.addView(top, Ui.fill());
        LinearLayout body = Ui.col(c);
        body.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 16));
        LinearLayout r1 = Ui.row(c);
        r1.addView(Ui.text(c, "The beach", 20, Ui.TEXT, Ui.W_BOLD), Ui.weight());
        r1.addView(Ui.text(c, counts[Types.Place.BEACH.ordinal()] + " here", 13, Ui.SUB, Ui.W_REGULAR));
        body.addView(r1);
        Object[] f = fireState(sim), m = foodState(sim, present), w = waterState(sim, present);
        LinearLayout tiles = Ui.row(c);
        tiles.setGravity(Gravity.TOP);
        tiles.addView(statTile(c, String.valueOf((int) sim.island.totalMeals(now)), "meals", (Integer) m[1]), Ui.weight());
        tiles.addView(Ui.space(c, 8, 1));
        tiles.addView(statTile(c, Units.gallonsWhole(sim.island.storedWaterLitres(now)), "water", (Integer) w[1]), Ui.weight());
        tiles.addView(Ui.space(c, 8, 1));
        tiles.addView(statTile(c, (String) f[2], "fire", (Integer) f[1]), Ui.weight());
        LinearLayout.LayoutParams tp = Ui.fill();
        tp.topMargin = Ui.dp(c, 10);
        body.addView(tiles, tp);
        camp.addView(body);
        camp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goPlace(Types.Place.BEACH); }
        });
        Ui.add(page, camp, 20, true);

        // Places
        List<Types.Place> places = new ArrayList<>();
        for (Types.Place pl : Types.Place.values()) {
            if (pl != Types.Place.BEACH && sim.island.isDiscovered(pl)) places.add(pl);
        }
        if (!places.isEmpty()) Ui.add(page, Ui.text(c, "Places", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
        for (int i = 0; i < places.size(); i += 2) {
            LinearLayout r = Ui.row(c);
            r.setGravity(Gravity.TOP);
            r.addView(placeCard(nav, places.get(i), counts, one), Ui.weight());
            r.addView(Ui.space(c, 12, 1));
            if (i + 1 < places.size()) r.addView(placeCard(nav, places.get(i + 1), counts, one), Ui.weight());
            else r.addView(new View(c), Ui.weight());
            Ui.add(page, r, 12, true);
        }
        int hidden = Types.Place.values().length - 1 - places.size();
        if (hidden > 0) {
            Ui.add(page, Ui.text(c, "More of the island is still unexplored.", 13, Ui.SUB, Ui.W_REGULAR), 12, true);
        }

        // Graves
        List<Person> dead = new ArrayList<>();
        for (Person p : sim.people) if (!p.alive) dead.add(p);
        if (!dead.isEmpty()) {
            LinearLayout g = Ui.card(c, 20, 0);
            g.setOrientation(LinearLayout.HORIZONTAL);
            g.setGravity(Gravity.CENTER_VERTICAL);
            g.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
            Bitmap mem = nav.eventImage(new EventLog.Entry(now, EventLog.DEATH, -1, "died"));
            if (mem != null) {
                LinearLayout.LayoutParams ip = Ui.lp(Ui.dp(c, 56), Ui.dp(c, 56));
                ip.rightMargin = Ui.dp(c, 12);
                g.addView(Ui.picture(c, mem, 14, false), ip);
            }
            LinearLayout txt = Ui.col(c);
            txt.addView(Ui.text(c, dead.size() == 1 ? "One grave" : dead.size() + " graves", 15, Ui.TEXT, Ui.W_BOLD));
            StringBuilder names = new StringBuilder();
            for (int i = dead.size() - 1; i >= 0 && i >= dead.size() - 3; i--) {
                if (names.length() > 0) names.append(", ");
                names.append(dead.get(i).fullName());
            }
            if (dead.size() > 3) names.append(" and ").append(dead.size() - 3).append(" before them");
            txt.addView(Ui.lines(Ui.text(c, names.toString(), 13, Ui.SUB, Ui.W_REGULAR), 2));
            g.addView(txt, Ui.weight());
            Ui.add(page, g, 22, true);
        }

        LinearLayout buttons = Ui.row(c);
        buttons.addView(Ui.button(c, "More", go(nav, CodexNav.PAGE_CODEX, 0)), Ui.weight());
        buttons.addView(Ui.space(c, 12, 1));
        buttons.addView(Ui.button(c, "Search", go(nav, CodexNav.PAGE_SEARCH, 0)), Ui.weight());
        Ui.add(page, buttons, 22, true);
        page.addView(Ui.space(c, 1, 16));
    }

    /** The island from above: coast, high ground, paths from camp, every found place and who is there. */
    private static View islandMap(final CodexNav nav, final Sim sim, final int[] counts) {
        final Context c = nav.context();
        final float[][] coast = {{1.0f,1.2f},{1.2f,2.6f},{1.6f,4.2f},{1.8f,6.2f},{2.4f,7.6f},{3.4f,8.05f},{5.0f,8.15f},
                {6.2f,7.5f},{7.4f,6.6f},{8.6f,5.4f},{9.6f,4.4f},{9.9f,3.4f},{9.2f,2.4f},{8.6f,1.6f},{7.8f,0.9f},
                {6.6f,0.4f},{5.2f,0.25f},{3.8f,0.5f},{2.4f,0.7f}};
        final float[][] high = {{4.9f,3.8f},{5.0f,5.6f},{5.6f,6.6f},{6.6f,6.4f},{7.4f,5.2f},{7.0f,4.0f},{5.9f,3.5f}};
        final float kmW = 10.9f, kmH = 8.5f;
        final android.graphics.Typeface tf = Ui.text(c, "", 11, Ui.TEXT, Ui.W_SEMI).getTypeface();
        View v = new View(c) {
            final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            float sx(float km) { return getWidth() * (0.04f + 0.92f * km / kmW); }
            float sy(float km) { return getHeight() * (0.96f - 0.92f * km / kmH); }
            android.graphics.Path blob(float[][] pts) {
                android.graphics.Path path = new android.graphics.Path();
                int n = pts.length;
                for (int i = 0; i <= n; i++) {
                    float[] a = pts[i % n], b = pts[(i + 1) % n];
                    float mx = (sx(a[0]) + sx(b[0])) / 2, my = (sy(a[1]) + sy(b[1])) / 2;
                    if (i == 0) path.moveTo(mx, my); else path.quadTo(sx(a[0]), sy(a[1]), mx, my);
                }
                path.close();
                return path;
            }
            @Override protected void onDraw(android.graphics.Canvas cv) {
                float u = getWidth() / 350f;
                cv.drawColor(0xFF11202B);
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(0xFF2D2A22);                       // shallows / sand rim
                cv.save(); cv.scale(1.05f, 1.05f, getWidth() / 2f, getHeight() / 2f); cv.drawPath(blob(coast), p); cv.restore();
                p.setColor(0xFF1F3327);                       // lowland green
                cv.drawPath(blob(coast), p);
                p.setColor(0xFF2B3A2C);                       // high ground
                cv.drawPath(blob(high), p);
                if (sim.island.isDiscovered(Types.Place.ISLET)) {
                    double[] it = com.castaway.sim.engine.Geography.at(Types.Place.ISLET);
                    p.setColor(0xFF2D2A22);
                    cv.drawCircle(sx((float) it[0]), sy((float) it[1]), 9 * u, p);
                    p.setColor(0xFF1F3327);
                    cv.drawCircle(sx((float) it[0]), sy((float) it[1]), 7 * u, p);
                }
                // Paths from camp to every found place
                double[] camp = com.castaway.sim.engine.Geography.at(Types.Place.BEACH);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(1.3f * u);
                p.setColor(0x55F4F4F5);
                p.setPathEffect(new android.graphics.DashPathEffect(new float[]{4 * u, 4 * u}, 0));
                for (Types.Place pl : Types.Place.values()) {
                    if (pl == Types.Place.BEACH || !sim.island.isDiscovered(pl)) continue;
                    double[] q = com.castaway.sim.engine.Geography.at(pl);
                    // Trails branch: each place joins the nearest known place that is closer to camp.
                    double[] via = camp;
                    double own = Math.hypot(q[0] - camp[0], q[1] - camp[1]), best = own;
                    for (Types.Place o : Types.Place.values()) {
                        if (o == pl || o == Types.Place.BEACH || !sim.island.isDiscovered(o)) continue;
                        double[] r = com.castaway.sim.engine.Geography.at(o);
                        if (Math.hypot(r[0] - camp[0], r[1] - camp[1]) >= own - 0.3) continue;
                        double d = Math.hypot(r[0] - q[0], r[1] - q[1]);
                        if (d < best) { best = d; via = r; }
                    }
                    cv.drawLine(sx((float) via[0]), sy((float) via[1]), sx((float) q[0]), sy((float) q[1]), p);
                }
                p.setPathEffect(null);
                p.setTypeface(tf);
                for (Types.Place pl : Types.Place.values()) {
                    if (!sim.island.isDiscovered(pl)) continue;
                    double[] q = com.castaway.sim.engine.Geography.at(pl);
                    float x = sx((float) q[0]), y = sy((float) q[1]);
                    int n = counts[pl.ordinal()];
                    boolean campHere = pl == Types.Place.BEACH;
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    p.setColor(campHere ? Ui.CORAL : n > 0 ? Ui.TEXT : 0xFF8E8E96);
                    cv.drawCircle(x, y, (campHere ? 7 : n > 0 ? 5.5f : 4) * u, p);
                    if (pl == sim.outpost.place) {
                        // The out-camp: a second fire on the map.
                        p.setStyle(android.graphics.Paint.Style.STROKE);
                        p.setStrokeWidth((sim.outpost.hut ? 2.2f : 1.4f) * u);
                        p.setColor(Ui.CORAL);
                        cv.drawCircle(x, y, 8.5f * u, p);
                        p.setStyle(android.graphics.Paint.Style.FILL);
                    }
                    if (n > 0) {
                        p.setColor(Ui.BG);
                        p.setTextAlign(android.graphics.Paint.Align.CENTER);
                        p.setTextSize((campHere ? 9 : 7.5f) * u);
                        p.setFakeBoldText(true);
                        cv.drawText(String.valueOf(n), x, y + 3 * u, p);
                        p.setFakeBoldText(false);
                    }
                    p.setColor(n > 0 || campHere ? Ui.TEXT : Ui.SUB);
                    p.setTextSize(9.5f * u);
                    // Labels sit on whichever side keeps them clear of their neighbours.
                    boolean left = q[0] > 7.9 && pl != Types.Place.CLIFFS || pl == Types.Place.STREAM || pl == Types.Place.SPRING
                            || pl == Types.Place.DEEP_JUNGLE || pl == Types.Place.FALLS
                            || pl == Types.Place.CRATER || pl == Types.Place.LAKE || pl == Types.Place.VALLEY
                            || pl == Types.Place.OLD_SETTLEMENT || pl == Types.Place.IRONWOOD_STAND;
                    float dy = pl == Types.Place.JUNGLE || pl == Types.Place.LAGOON ? -5f
                            : pl == Types.Place.COVE || pl == Types.Place.STREAM ? 9f : pl == Types.Place.DEEP_JUNGLE ? -3f : 3.5f;
                    boolean below = pl == Types.Place.SIGNAL_POINT || pl == Types.Place.OLD_SETTLEMENT
                            || pl == Types.Place.SEA_CAVES || pl == Types.Place.ISLET;
                    if (pl == Types.Place.HILLTOP) left = true;
                    if (campHere) {
                        p.setTextAlign(android.graphics.Paint.Align.CENTER);
                        cv.drawText("Camp", x, y + 17 * u, p);
                    } else if (below || pl == Types.Place.DEEP_JUNGLE) {
                        p.setTextAlign(android.graphics.Paint.Align.CENTER);
                        cv.drawText(Facts.place(pl), x, y + (below ? 15 : -8) * u, p);
                    } else {
                        p.setTextAlign(left ? android.graphics.Paint.Align.RIGHT : android.graphics.Paint.Align.LEFT);
                        cv.drawText(Facts.place(pl), x + (left ? -9 : 9) * u, y + dy * u, p);
                    }
                }
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) return true;
                if (e.getAction() != android.view.MotionEvent.ACTION_UP) return false;
                Types.Place best = null;
                float bestD = Ui.dp(c, 30);
                for (Types.Place pl : Types.Place.values()) {
                    if (!sim.island.isDiscovered(pl)) continue;
                    double[] q = com.castaway.sim.engine.Geography.at(pl);
                    float d = (float) Math.hypot(e.getX() - sx((float) q[0]), e.getY() - sy((float) q[1]));
                    if (d < bestD) { bestD = d; best = pl; }
                }
                if (best != null) nav.goPlace(best);
                return true;
            }
        };
        android.widget.FrameLayout box = Ui.ratioBox(c, kmH / kmW);
        box.addView(v, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.clip(box, 24);
        return box;
    }

    private static View statTile(Context c, String value, String label, int color) {
        LinearLayout t = Ui.col(c);
        t.setBackground(Ui.round(Ui.RAISED, 14, c));
        t.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        t.addView(Ui.lines(Ui.text(c, value, 20, color, Ui.W_BOLD), 1));
        t.addView(Ui.text(c, label, 12, Ui.SUB, Ui.W_REGULAR));
        return t;
    }

    private static View placeCard(final CodexNav nav, final Types.Place pl, int[] counts, Person[] one) {
        Context c = nav.context();
        LinearLayout card = Ui.card(c, 20, 0);
        FrameLayout box = Ui.ratioBox(c, 2f / 3f);
        Bitmap bmp = nav.placeImage(pl);
        View pic = bmp != null ? Ui.picture(c, bmp, 0, false) : Ui.initial(c, Facts.place(pl), 32, 0);
        box.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(box, Ui.fill());
        LinearLayout body = Ui.col(c);
        body.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 12));
        body.addView(Ui.lines(Ui.text(c, Facts.place(pl), 15, Ui.TEXT, Ui.W_BOLD), 1));
        int n = counts[pl.ordinal()];
        String who = n == 0 ? "Nobody here" : n == 1 ? one[pl.ordinal()].firstName + " is here" : n + " people here";
        body.addView(Ui.lines(Ui.text(c, who, 13, n > 0 ? Ui.CORAL : Ui.SUB, Ui.W_REGULAR), 1));
        card.addView(body);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goPlace(pl); }
        });
        return card;
    }

    // ============================================================== History

    /** {@code who} is 0 for the whole island, or a person's id + 1. */
    static void history(final CodexNav nav, Sim sim, LinearLayout page, int who) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        final int personId = who - 1;
        Person p = personId >= 0 ? Facts.byId(sim, personId) : null;
        if (p != null) {
            LinearLayout head = Ui.row(c);
            head.addView(Ui.iconButton(c, '<', Ui.CARD, new View.OnClickListener() {
                @Override public void onClick(View v) { nav.goBack(); }
            }), Ui.lp(Ui.dp(c, 44), Ui.dp(c, 44)));
            LinearLayout.LayoutParams tp = Ui.weight();
            tp.leftMargin = Ui.dp(c, 12);
            head.addView(Ui.lines(Ui.text(c, p.firstName + "'s story", 26, Ui.TEXT, Ui.W_BOLD), 1), tp);
            Ui.add(page, head, 16, true);
        } else {
            Ui.add(page, Ui.title(c, "History", "Day " + (Facts.today(sim) + 1)), 16, true);
        }

        LinearLayout seg = Ui.row(c);
        String[] names = {"Summary", "Everything"};
        for (int i = 0; i < 2; i++) {
            final boolean all = i == 1;
            boolean on = historyAll == all;
            TextView t = Ui.text(c, names[i], 15, on ? Ui.CARD : Ui.SUB, Ui.W_SEMI);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Ui.dp(c, 36));
            t.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setCornerRadius(Ui.dp(c, 18));
            pill.setColor(on ? Ui.TEXT : Ui.CARD);
            pill.setStroke(Math.max(1, Ui.dp(c, 1)), on ? Ui.TEXT : Ui.LINE);
            t.setBackground(pill);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { historyAll = all; historyPages = 1; nav.refresh(); }
            });
            LinearLayout.LayoutParams gp = Ui.wrap();
            gp.rightMargin = Ui.dp(c, 6);
            seg.addView(t, gp);
        }
        Ui.add(page, seg, 12, true);

        long now = sim.elapsedMinutes;
        long span = (historyAll ? 2L : 10L) * historyPages * Sim.DAY_MINUTES;
        if (historyAll) {
            List<Facts.Row> list = Facts.merged(sim, Facts.highlights(sim, now - span, 400 * historyPages, 1, personId));
            if (list.isEmpty()) Ui.add(page, Ui.text(c, "Nothing to tell yet.", 15, Ui.SUB, Ui.W_REGULAR), 24, true);
            long day = -1;
            LinearLayout card = null;
            for (int i = 0; i < list.size(); i++) {
                Facts.Row r = list.get(i);
                long d = Facts.day(r.e.minute);
                if (d != day) {
                    day = d;
                    Ui.add(page, Ui.text(c, dayLabel(sim, d), 15, Ui.SUB, Ui.W_SEMI), 22, true);
                    card = Ui.card(c, 20, 0);
                    card.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 4));
                    Ui.add(page, card, 10, true);
                }
                boolean last = i == list.size() - 1 || Facts.day(list.get(i + 1).e.minute) != d;
                card.addView(Facts.feedRow(c, sim, r, last));
            }
        } else {
            // One small card per day: the big moments, then the rest as counts.
            List<EventLog.Entry> all = Facts.highlights(sim, now - span, 100000, 25, personId);
            long firstDay = Facts.day(Math.max(0, now - span));
            long seenDay = seenUpTo(sim) < 0 ? Long.MAX_VALUE : Facts.day(seenUpTo(sim));
            boolean any = false;
            for (long d = Facts.today(sim); d >= firstDay; d--) {
                List<EventLog.Entry> day = new ArrayList<>();
                for (EventLog.Entry e : all) if (Facts.day(e.minute) == d) day.add(e);
                if (day.isEmpty() && personId >= 0) continue;
                any = true;
                Ui.add(page, dayCard(nav, sim, d, day, d >= seenDay), 12, true);
            }
            if (!any) Ui.add(page, Ui.text(c, "Nothing to tell yet.", 15, Ui.SUB, Ui.W_REGULAR), 24, true);
        }
        if (now - span > 0 && historyPages < 12) {
            Ui.add(page, Ui.button(c, "Show earlier days", new View.OnClickListener() {
                @Override public void onClick(View v) { historyPages++; nav.refresh(); }
            }), 22, true);
        }
        page.addView(Ui.space(c, 1, 16));
    }

    private static String dayLabel(Sim sim, long d) {
        long ago = Facts.today(sim) - d;
        return "Day " + (d + 1) + (ago == 0 ? " \u00b7 today" : ago == 1 ? " \u00b7 yesterday" : "");
    }

    /** A whole day in one small card. Tap to open it up. */
    private static View dayCard(final CodexNav nav, Sim sim, final long d, List<EventLog.Entry> day, boolean fresh) {
        Context c = nav.context();
        final boolean open = openDays.contains(d);
        LinearLayout card = Ui.card(c, 20, 0);
        card.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 12));
        LinearLayout head = Ui.row(c);
        head.addView(Ui.text(c, dayLabel(sim, d), 16, Ui.TEXT, Ui.W_BOLD));
        if (fresh) {
            LinearLayout.LayoutParams np = Ui.wrap();
            np.leftMargin = Ui.dp(c, 8);
            head.addView(Ui.chip(c, "New", Ui.CORAL, Ui.CORAL_BG), np);
        }
        View gap = new View(c);
        head.addView(gap, Ui.weight());
        head.addView(Ui.text(c, open ? "Close" : "Open the day", 14, Ui.BLUE, Ui.W_SEMI));
        card.addView(head);

        List<EventLog.Entry> key = new ArrayList<>(), rest = new ArrayList<>();
        for (EventLog.Entry e : day) (Facts.weightOf(e) >= 65 ? key : rest).add(e);
        List<Facts.Row> rows = Facts.merged(sim, open ? day : key);
        int max = open ? rows.size() : Math.min(rows.size(), 4);
        for (int i = 0; i < max; i++) card.addView(Facts.feedRow(c, sim, rows.get(i), i == max - 1));
        if (!open) {
            // The next most notable things in plain words, then a count of the rest.
            java.util.Collections.sort(rest, new Comparator<EventLog.Entry>() {
                @Override public int compare(EventLog.Entry a, EventLog.Entry b) {
                    int w = Facts.weightOf(b) - Facts.weightOf(a);
                    return w != 0 ? w : Long.compare(b.minute, a.minute);
                }
            });
            int fireOut = 0;
            for (EventLog.Entry e : rest) if (Facts.fireWentOut(e)) fireOut++;
            List<Facts.Row> minor = Facts.merged(sim, rest);
            StringBuilder note = new StringBuilder();
            int used = 0;
            if (fireOut > 0) { note.append(fireOut == 1 ? "The fire went out." : "The fire went out " + fireOut + " times."); used++; }
            for (Facts.Row r : minor) {
                if (used >= (rows.isEmpty() ? 3 : 2)) break;
                if (Facts.fireWentOut(r.e) || Facts.weightOf(r.e) < 40) continue;
                if (note.length() > 0) note.append(' ');
                note.append(Facts.split(r.e.text)[0]);
                used++;
            }
            if (rows.size() > max) { note.append(note.length() > 0 ? " " : "").append("And ").append(rows.size() - max).append(" more big moments."); }
            if (note.length() == 0 && rows.isEmpty()) note.append("A quiet, ordinary day.");
            if (note.length() > 0) {
                LinearLayout.LayoutParams qp = Ui.fill();
                qp.topMargin = Ui.dp(c, rows.isEmpty() ? 6 : 4);
                card.addView(Ui.lines(Ui.text(c, note.toString(), 14, Ui.SUB, Ui.W_REGULAR), 4), qp);
            }
            int more = minor.size() - used;
            if (more > 0) {
                LinearLayout.LayoutParams mp = Ui.fill();
                mp.topMargin = Ui.dp(c, 6);
                card.addView(Ui.text(c, more + " smaller things", 12, Ui.SUB, Ui.W_SEMI), mp);
            }
        }
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (open) openDays.remove(d); else openDays.add(d);
                nav.refresh();
            }
        });
        return card;
    }

    // ========================================================== More detail

    /** Body, mind, skills and ties for one person, in the new look. */
    static void personData(final CodexNav nav, Sim sim, LinearLayout page, int id) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        final Person p = Facts.byId(sim, id);
        if (p == null) return;
        View.OnClickListener back = new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goBack(); }
        };
        Ui.add(page, Ui.backTitle(c, p.firstName + " in detail", back), 16, true);

        if (Facts.present(p)) {
            if (!p.body.conditions.isEmpty()) {
                Ui.add(page, Ui.text(c, "Injuries and illness", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
                LinearLayout card = Ui.card(c, 20, 16);
                boolean first = true;
                for (BodyCondition bc : p.body.conditions) {
                    LinearLayout r = Ui.row(c);
                    LinearLayout.LayoutParams rp = Ui.fill();
                    if (!first) rp.topMargin = Ui.dp(c, 10);
                    first = false;
                    int col = bc.severity >= 60 ? Ui.RED : bc.severity >= 25 ? Ui.AMBER : Ui.SUB;
                    r.addView(Ui.lines(Ui.text(c, Facts.conditionName(bc), 15, Ui.TEXT, Ui.W_SEMI), 1), Ui.weight());
                    r.addView(Ui.text(c, (bc.severity >= 60 ? "serious" : bc.severity >= 25 ? "moderate" : "minor")
                            + (bc.treated ? " · treated" : ""), 13, col, Ui.W_SEMI));
                    card.addView(r, rp);
                }
                Ui.add(page, card, 12, true);
            }

            Ui.add(page, Ui.text(c, "Needs", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
            LinearLayout needs = Ui.card(c, 20, 0);
            needs.setPadding(Ui.dp(c, 16), Ui.dp(c, 9), Ui.dp(c, 16), Ui.dp(c, 9));
            String[] nn = {"Fed", "Water", "Sleep", "Warmth", "Shelter", "Safety", "Company", "Clean", "Comfort"};
            double[] nv = {p.body.hunger, p.body.thirst, p.body.sleep, p.body.warmth, p.body.shelter,
                    p.body.safety, p.body.social, p.body.hygiene, p.body.comfort};
            for (int i = 0; i < nn.length; i++) needs.addView(Ui.bar(c, nn[i], nv[i], Ui.level(nv[i])));
            Ui.add(page, needs, 12, true);

            if (p.ageYears >= 4) {
                Ui.add(page, Ui.text(c, "Mind", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
                LinearLayout mind = Ui.card(c, 20, 0);
                mind.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 9));
                String will = p.mind.hasGivenUp() ? "Has given up. Barely trying any more."
                        : p.mind.isWithdrawing() ? "Withdrawing: eating less, keeping away from the others."
                        : p.mind.willToLive < 50 ? "Hope is wearing thin." : "Still holding on.";
                mind.addView(Ui.text(c, will, 15, p.mind.willToLive < 30 ? Ui.RED : p.mind.willToLive < 50
                        ? Ui.AMBER : Ui.SUB, Ui.W_REGULAR));
                mind.addView(Ui.space(c, 1, 6));
                mind.addView(Ui.bar(c, "Will to live", p.mind.willToLive, Ui.level(p.mind.willToLive)));
                mind.addView(Ui.bar(c, "Mood", p.mind.mood, Ui.level(p.mind.mood)));
                mind.addView(Ui.bar(c, "Hope", p.mind.hope, Ui.level(p.mind.hope)));
                mind.addView(Ui.bar(c, "Morale", p.mind.morale, Ui.level(p.mind.morale)));
                mind.addView(Ui.bar(c, "Stress", p.mind.stress, Ui.level(100 - p.mind.stress)));
                mind.addView(Ui.bar(c, "Fear", p.mind.fear, Ui.level(100 - p.mind.fear)));
                mind.addView(Ui.bar(c, "Homesick", p.mind.homesickness, Ui.level(100 - p.mind.homesickness)));
                mind.addView(Ui.bar(c, "Grief", p.mind.grief, Ui.level(100 - p.mind.grief)));
                Ui.add(page, mind, 12, true);
            }
        }

        // Skills actually practised
        List<Types.Skill> skills = new ArrayList<>();
        for (Types.Skill sk : Types.Skill.values()) if (p.skillAttempts[sk.ordinal()] > 0 || p.skill(sk) > 0) skills.add(sk);
        Collections.sort(skills, new Comparator<Types.Skill>() {
            @Override public int compare(Types.Skill a, Types.Skill b) { return Double.compare(p.skill(b), p.skill(a)); }
        });
        if (!skills.isEmpty()) {
            Ui.add(page, Ui.text(c, "Skills", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
            LinearLayout card = Ui.card(c, 20, 0);
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 9), Ui.dp(c, 16), Ui.dp(c, 9));
            for (Types.Skill sk : skills) card.addView(Ui.bar(c, WikiUi.pretty(sk.name()), p.skill(sk), Ui.CORAL));
            Ui.add(page, card, 12, true);
        }

        // Everyone they know
        List<Person> others = new ArrayList<>();
        for (Person o : sim.people) if (o.id != p.id && o.ageYears >= 1 && !o.departed) others.add(o);
        Collections.sort(others, new Comparator<Person>() {
            @Override public int compare(Person a, Person b) { return Double.compare(p.affinityTo(b.id), p.affinityTo(a.id)); }
        });
        if (!others.isEmpty()) {
            Ui.add(page, Ui.text(c, "How " + (p.female ? "she" : "he") + " feels about people", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
            LinearLayout card = Ui.card(c, 20, 0);
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
            for (final Person o : others) {
                double aff = p.affinityTo(o.id);
                LinearLayout r = Ui.row(c);
                r.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
                r.addView(Ui.face(c, nav.portraitFor(o.fullName()), o.firstName, 36, 0, !o.alive));
                LinearLayout mid = Ui.col(c);
                mid.addView(Ui.lines(Ui.text(c, o.firstName + (o.alive ? "" : " (died)"), 15, Ui.TEXT, Ui.W_SEMI), 1));
                mid.addView(Ui.lines(Ui.text(c, WikiUi.affinityWord(aff), 13, Ui.SUB, Ui.W_REGULAR), 1));
                LinearLayout.LayoutParams mp = Ui.weight();
                mp.leftMargin = Ui.dp(c, 12);
                r.addView(mid, mp);
                int col = aff >= 30 ? Ui.GREEN : aff <= -15 ? Ui.AMBER : Ui.SUB;
                r.addView(Ui.text(c, WikiUi.signed(aff), 14, col, Ui.W_SEMI));
                r.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, o.id));
                card.addView(r);
            }
            Ui.add(page, card, 12, true);
        }

        if (!p.mind.memories.isEmpty()) {
            Ui.add(page, Ui.text(c, "What stayed with " + (p.female ? "her" : "him"), 20, Ui.TEXT, Ui.W_BOLD), 22, true);
            LinearLayout card = Ui.card(c, 20, 16);
            int shown = 0;
            for (int i = p.mind.memories.size() - 1; i >= 0 && shown < 10; i--, shown++) {
                LinearLayout.LayoutParams mp = Ui.fill();
                if (shown > 0) mp.topMargin = Ui.dp(c, 10);
                card.addView(Ui.text(c, p.mind.memories.get(i), 15, Ui.SUB, Ui.W_REGULAR), mp);
            }
            Ui.add(page, card, 12, true);
        }

        Ui.add(page, Ui.button(c, "Every recorded number", go(nav, CodexNav.PAGE_PERSON_RAW, p.id)), 22, true);
        page.addView(Ui.space(c, 1, 16));
    }

    // ================================================================ Place

    static void place(final CodexNav nav, Sim sim, LinearLayout page, final Types.Place pl) {
        Facts.noteFaces(sim);
        Context c = nav.context();
        View.OnClickListener back = new View.OnClickListener() {
            @Override public void onClick(View v) { nav.goBack(); }
        };
        if (pl == null || !sim.island.isDiscovered(pl)) {
            Ui.add(page, Ui.backTitle(c, "Not found yet", back), 16, true);
            Ui.add(page, Ui.text(c, "Nobody has found this place yet. It will appear once they do.", 15, Ui.SUB,
                    Ui.W_REGULAR), 16, true);
            return;
        }
        String name = pl == Types.Place.BEACH ? "The beach" : Facts.place(pl);
        FrameLayout hero = new FrameLayout(c);
        Bitmap bmp = nav.placeImage(pl);
        View pic = bmp != null ? Ui.picture(c, bmp, 0, false) : Ui.initial(c, Facts.place(pl), 72, 0);
        hero.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, bmp != null ? 240 : 160)));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44));
        bp.leftMargin = Ui.dp(c, 16);
        bp.topMargin = Ui.dp(c, 16);
        hero.addView(Ui.iconButton(c, '<', Ui.BG, back), bp);
        page.addView(hero, Ui.fill());

        TextView title = Ui.text(c, name, 30, Ui.TEXT, Ui.W_BOLD);
        title.setLetterSpacing(-0.02f);
        Ui.add(page, title, 20, true);
        long found = sim.island.discoveredMinute[pl.ordinal()];
        Ui.add(page, Ui.text(c, found > 0 ? "Found on day " + (Facts.day(found) + 1) : "Known since day 1",
                15, Ui.SUB, Ui.W_REGULAR), 8, true);

        String about = CodexPagesA.placeDescription(pl);
        if (about != null && !about.isEmpty()) {
            Ui.add(page, Ui.text(c, about, 15, Ui.SUB, Ui.W_REGULAR), 14, true);
        }

        // Two numbers
        int danger = com.castaway.sim.engine.Island.placeDanger(sim, pl);
        Types.Resource[] res = sim.island.placeResourcesAt(pl);
        LinearLayout two = Ui.row(c);
        two.setGravity(Gravity.TOP);
        two.addView(numberTile(c, danger >= 60 ? "High" : danger >= 30 ? "Some" : "Low", "danger here"), Ui.weight());
        two.addView(Ui.space(c, 12, 1));
        int walk = com.castaway.sim.engine.Geography.walkMinutes(Types.Place.BEACH, pl);
        two.addView(numberTile(c, pl == Types.Place.BEACH ? "Camp" : walk >= 90 ? String.format("%.1f h", walk / 60.0)
                : walk + " min", pl == Types.Place.BEACH ? "where they live" : "walk from camp"), Ui.weight());
        Ui.add(page, two, 20, true);
        if (pl == sim.outpost.place) {
            long since = Facts.day(sim.outpost.foundedMinute) + 1;
            Ui.add(page, Ui.text(c, (sim.outpost.hut
                    ? "The second camp. There is a hut here, a smoking rack and a fire ring."
                    : "The out-camp. People walk out from the beach to fish here for days at a time.")
                    + " First used on day " + since + "; " + sim.outpost.stays
                    + (sim.outpost.stays == 1 ? " stay" : " stays") + " so far.", 15, Ui.CORAL, Ui.W_SEMI), 16, true);
        }

        if (res != null && res.length > 0) {
            List<View> chips = new ArrayList<>();
            for (Types.Resource r : res) chips.add(bigChip(c, WikiUi.pretty(r.name()), Ui.TEXT, Ui.RAISED));
            Ui.add(page, flow(c, chips), 12, true);
        }

        // Who is here
        List<Person> here = new ArrayList<>();
        for (Person p : sim.people) if (Facts.present(p) && p.location == pl) here.add(p);
        Ui.add(page, Ui.text(c, here.isEmpty() ? "Nobody is here right now" : "Here now", 20, Ui.TEXT, Ui.W_BOLD), 22, true);
        if (!here.isEmpty()) {
            LinearLayout card = Ui.card(c, 20, 0);
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
            for (Person p : here) {
                LinearLayout r = Ui.row(c);
                r.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
                r.addView(Ui.face(c, nav.portraitFor(p.fullName()), p.firstName, 40, 0, false));
                LinearLayout mid = Ui.col(c);
                mid.addView(Ui.text(c, p.firstName, 15, Ui.TEXT, Ui.W_SEMI));
                mid.addView(Ui.text(c, Facts.doing(p), 13, Ui.SUB, Ui.W_REGULAR));
                LinearLayout.LayoutParams mp = Ui.weight();
                mp.leftMargin = Ui.dp(c, 12);
                r.addView(mid, mp);
                r.setOnClickListener(go(nav, CodexNav.PAGE_PERSON, p.id));
                card.addView(r);
            }
            Ui.add(page, card, 12, true);
        }

        Ui.add(page, Ui.button(c, "Everything recorded here", new View.OnClickListener() {
            @Override public void onClick(View v) { nav.go(CodexNav.PAGE_PLACE_RAW, pl.ordinal()); }
        }), 22, true);
        page.addView(Ui.space(c, 1, 16));
    }
}

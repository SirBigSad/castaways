package com.castaway.sim;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.graphics.Bitmap;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Aliveness;
import com.castaway.sim.engine.Calendar;
import com.castaway.sim.engine.Climate;
import com.castaway.sim.engine.Customs;
import com.castaway.sim.engine.Disease;
import com.castaway.sim.engine.Escape;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Faction;
import com.castaway.sim.engine.Fire;
import com.castaway.sim.engine.Generations;
import com.castaway.sim.engine.Island;
import com.castaway.sim.engine.Macro;
import com.castaway.sim.engine.Moon;
import com.castaway.sim.engine.Ocean;
import com.castaway.sim.engine.OutsideWorld;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Structure;
import com.castaway.sim.engine.Tides;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.Units;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Castaway Codex — Island (home) screen (CODEX-DESIGN.md 5.1, 8.5).
 *
 * <p>Restyle of {@code MainActivity.renderHome} — the SPEC for what this
 * page shows is that method (plus {@code addRightNowSection},
 * {@code addPictureLinkCard}, {@code addWatchedSection},
 * {@code islandDateLine}, {@code customsSummary}, {@code countStructures}
 * and {@code buildAwaySummary}); this file changes only how it looks.
 * Nothing renderHome shows is dropped: header/infobox, Right now,
 * away/welcome, extinction state, picture link card, Weather,
 * "The island today", Night, map, front-page links, Who's alive,
 * Remembered, Fire/food/water, Factions, Places, Recently (10),
 * Watched pages, categories footer — then the "All data" safety net.
 * Inventory rows covered: 62-109 (the whole home page).
 *
 * <p>Presentation ONLY from {@link CodexWidgets} + {@link CodexTheme}:
 * no raw hex, font name or spacing literal in this file. Sim engine
 * untouched: read-only Sim access, no RNG consumed, no state mutated.
 * Plain Java + framework Views only, minSdk 26.
 *
 * <p>v1.8.11 (Codex redesign, doc 5.1 / 4.1-4.3): home order follows
 * the 3-second test — paused banner (when paused) → status strip →
 * NEEDS ATTENTION → DAY key number + chips → Since-you-left digest →
 * pinned shelf → map card → CAMP card (now Food / Water / Shelter /
 * Morale) → Stats entry → Latest log — then every legacy section in
 * its old relative order (golden rule: restyle, never remove).
 *
 * <p>Mapping decisions (see also the handoff report):
 * <ul>
 *   <li>Map on top (mockup: a compact card, {@link CodexTheme#MAP_HEIGHT}dp
 *       — NOT doc 5.1's ~55% of screen) reuses {@link IslandMapView}
 *       with its discovered set; tap a marker to open that place via
 *       {@code nav.goPlace}. Survivor portrait pins over the map are not
 *       possible in a plain LinearLayout, so pins are a horizontal strip
 *       of portrait chips directly under the map card, each labelled with
 *       the living person's current place; the map keeps its own place
 *       markers. Camp is marked with an ember "▲" chip as the card's
 *       bottom row. Unexplored areas stay fogged via the
 *       map's discovered set (undiscovered places are never drawn).
 *       The map's own palette (beige island, orange markers) is drawn
 *       by IslandMapView, which this worker does not own — the mockup's
 *       dark-teal / dark-green / dots palette is a recolour for the
 *       coordinator (see suite-v188/conformance-gaps.md §1.2).
 *   <li>The doc's camp {food, water, shelter, morale} 0-100 aggregate
 *       does NOT exist in the engine (inventory finding b). Each bar is
 *       derived from a real value and the raw count is shown in the
 *       "Fire, food &amp; water" infobox below, exactly like Food/Water:
 *       Food = total meals, full bar at 10 meals per living person;
 *       Water = stored litres, full bar at 3 days' supply per living
 *       person (9 litres each); Shelter = shelter/lean-to count
 *       (SHELTER + LEAN_TO only, {@code countStructures}), full bar at
 *       one shelter per living person, bar colour STAT_HEALTH (doc 9.3:
 *       shelter is survival/condition); Morale = mean mind.morale
 *       across living people (already 0-100). With nobody alive the
 *       bars read 0 and the raw counts still show.
 *   <li>"Needs attention" severity (derived, no engine field): health
 *       &lt; 50 scores 3, &lt; 70 scores 2, &lt; 85 scores 1; will to live
 *       &lt; 15 scores 3, &lt; 30 scores 2; thirst or hunger &lt; 25 scores
 *       2 each; a manifested infection scores 2; any condition at
 *       severity &gt;= 50 scores 1. Only a score above 0 is listed,
 *       sorted by score descending, then lowest health first.
 *       Score &gt;= 5 reads Critical, &gt;= 3 Warning, otherwise Watch.
 *   <li>Sheet behaviour: v1.8.6 showed camp totals / needs / latest log
 *       in a draggable sheet. The mockups show plain cards instead, so
 *       v1.8.8 renders CAMP and NEEDS ATTENTION as entry cards and
 *       "Latest log" as its own section — no grab handle, no collapse.
 *   <li>Log: "Latest log" shows the latest 3 lines + "See full log"
 *       (doc 5.1); the "Recently on the island" section below the sheet
 *       keeps the newest 10 (inventory row 106: keep 10, do not trim).
 *   <li>Picture-link state: {@link CodexNav} exposes no Drive-link
 *       state, and DriveLink / WikiUi are outside this file's compile
 *       set, so the card reads the same stored state DriveLink writes
 *       (SharedPreferences "castaway-drive": tree URI, last error,
 *       last sync) and the persisted URI permissions, read-only, and
 *       renders all four states from addPictureLinkCard (never linked,
 *       link lost, error, linked quiet line). A nav accessor for this
 *       state would remove the duplicated preference names.
 *   <li>Clock/date lines replicate WikiUi's formats locally
 *       ("Day N · h:mm AM/PM (day/night)", "Day N, h:mm AM/PM",
 *       "EEE, MMM d, yyyy · h:mm a") because WikiUi is outside this
 *       file's compile set. Time-of-day word is derived from the hour
 *       (Dawn 5-8, Day 8-17, Dusk 17-19, Night otherwise); the engine
 *       has no time-of-day string field.
 *   <li>Categories footer: CodexNav has no "open Search with a term"
 *       call, so each category chip navigates to the Search tab.
 *   <li>Saved player note (article header, inventory rows 28-31):
 *       CodexNav has no note reader, so the note cannot be shown here;
 *       Edit still opens the editor via nav.openNoteEditor.
 * </ul>
 */
public final class CodexIsland {

    private CodexIsland() {}

    /** Camp bar goals, in the derivation documented on the class. */
    private static final int FOOD_FULL_MEALS_PER_PERSON = 10;
    private static final int WATER_FULL_LITRES_PER_PERSON = 9;
    private static final int NEEDS_SCORE_CRITICAL = 5;
    private static final int NEEDS_SCORE_WARNING = 3;

    /** Log lines in "Latest log" (doc 5.1) and in "Recently" (inventory 106). */
    private static final int SHEET_LOG_LINES = 3;
    private static final int RECENT_LOG_LINES = 10;

    /** "Since you left" digest: at most this many log lines (doc 4.3). */
    private static final int SYL_MAX_ITEMS = 5;

    /** SharedPreferences file for pins / dismissals — the same
     * "castaway-ui" file CodexSurvivor stores "pinned_keys" in. */
    private static final String UI_PREFS_NAME = "castaway-ui";
    private static final String PINNED_KEYS = "pinned_keys";
    /** "Since you left" dismissal: the lastSeenMinute it was dismissed at. */
    private static final String SYL_DISMISSED_KEY = "syl_dismissed";

    /** Stats page kind — the shell chunk adds PAGE_STATS = 104 to
     * CodexNav; this literal stands in until then (same value). */
    private static final int PAGE_STATS = 104;

    /** Drive-link stored state, mirroring DriveLink's keys (read-only). */
    private static final String DRIVE_PREFS = "castaway-drive";
    private static final String DRIVE_KEY_TREE_URI = "tree_uri";
    private static final String DRIVE_KEY_LAST_SYNC_MS = "last_sync_ms";
    private static final String DRIVE_KEY_LAST_ERROR = "last_error";

    // ------------------------------------------------------------ entry point

    /**
     * Renders the Island home page into {@code content}.
     *
     * @param awaySummary the "While you were away" text MainActivity
     *                    builds (nullable — the welcome card renders
     *                    when it is null, i.e. first run).
     */
    public static void render(CodexNav nav, Sim sim, LinearLayout content,
            String awaySummary) {
        Context ctx = nav.context();
        Island isl = sim.island;
        int day = sim.dayNumber() + 1;
        int alive = sim.aliveCount();

        // --- doc 5.1 order (3-second test): paused banner → status
        // strip → alerts → key number → since you left → pinned shelf
        // → map → camp totals → Stats → Latest log. Everything the old
        // home page shows is kept below, in its old relative order.
        if (CodexPrefs.isPaused(ctx)) {
            addPausedBanner(nav, content);
        }
        addStatusStrip(nav, sim, content);
        addNeedsAttentionCard(nav, sim, content);
        addKeyNumber(nav, sim, content);
        addSinceYouLeftCard(nav, sim, content);
        addPinnedShelf(nav, sim, content);
        addMap(nav, sim, content);
        addCampTotalsCard(nav, sim, content);
        addStatsEntry(nav, content);
        addSheetLog(nav, sim, content);

        // --- header: title, date line, Talk / Edit / History / Watch ---
        addTitle(content, "Castaway Island");
        addBodyText(content, islandDateLine(sim));
        addHeaderActions(nav, content);

        // --- saved player note (inventory rows 28/31); "Edit note" lives in
        // the header actions above and opens nav.openNoteEditor("home", ...).
        String homeNote = nav.readNote("home");
        if (homeNote != null && !homeNote.isEmpty()) {
            addBodyText(content, homeNote);
        }

        // --- hero picture (inventory 63) + infobox (inventory 62) ---
        Bitmap hero = null;
        try {
            hero = nav.islandImage();
        } catch (Exception ignored) {
            // No image: the infobox renders without one, as before.
        }
        if (hero != null) {
            ImageView heroView = new ImageView(ctx);
            heroView.setImageBitmap(hero);
            heroView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            heroView.setContentDescription("Aerial view of Castaway Island");
            LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    CodexTheme.dp(ctx, CodexTheme.SPACE_32 * 4));
            heroView.setLayoutParams(heroLp);
            content.addView(heroView);
            addSmallText(content, "Aerial view of Castaway Island");
        }
        List<CodexWidgets.InfoRow> infoRows = new ArrayList<>();
        infoRows.add(new CodexWidgets.InfoRow("Day", String.valueOf(day)));
        infoRows.add(new CodexWidgets.InfoRow("Population",
                alive + " of " + sim.people.size()));
        infoRows.add(new CodexWidgets.InfoRow("Weather",
                Units.temp(isl.tempC) + " · " + (int) isl.humidity + "% · "
                        + Units.wind(isl.windKmh)));
        // v1.8.12 W5 (deep gap 19): two fires, two labels — the cooking
        // fire and the signal fire are separate states, shown together
        // so "no fire" can never hide a burning signal fire (or the
        // reverse).
        infoRows.add(new CodexWidgets.InfoRow("Fire",
                "Cooking fire: " + (isl.fireLit ? "lit" : "out") + " · " + Escape.signalSummary(sim)));
        infoRows.add(new CodexWidgets.InfoRow("Food",
                (int) isl.totalMeals(sim.elapsedMinutes) + " meals"));
        infoRows.add(new CodexWidgets.InfoRow("Water",
                Units.gallons(isl.storedWaterLitres(sim.elapsedMinutes))));
        content.addView(CodexWidgets.infobox(ctx, infoRows));

        // --- below, in renderHome order ---
        addRightNowSection(nav, sim, content);
        addAwayOrWelcome(nav, content, awaySummary);
        addExtinctionSection(nav, sim, content);
        addPictureLinkCard(nav, content);
        addWeatherSection(nav, sim, content);
        addIslandTodayCard(nav, sim, content);
        addSystemLinks(nav, content);
        addNightSection(nav, sim, content);
        addWhosAliveSection(nav, sim, content);
        addRememberedSection(nav, sim, content);
        addCampCard(nav, sim, content);
        addFactionsSection(nav, sim, content);
        addPlacesSection(nav, sim, content);
        addRecentLogSection(nav, sim, content);
        addWatchedSection(nav, sim, content);
        addCategoriesFooter(nav, content);

        // --- Tier 3 safety net (doc 8.5): every island field, raw ---
        CodexEntity.allData(nav, content, "All data", sim.island, sim);
    }

    // ------------------------------------------------------------ header / key

    private static void addHeaderActions(final CodexNav nav, LinearLayout content) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(CodexWidgets.chip(ctx, "Talk", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.scrollToSectionExact("Who's alive");
            }
        }));
        row.addView(CodexWidgets.chip(ctx, "Edit note", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.openNoteEditor("home", "Castaway Island");
            }
        }));
        row.addView(CodexWidgets.chip(ctx, "History", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(CodexNav.PAGE_LOG, -1);
            }
        }));
        final boolean watched = nav.isWatched("home");
        row.addView(CodexWidgets.chip(ctx, watched ? "Unwatch" : "Watch",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.setWatched("home", !nav.isWatched("home"));
                        nav.refresh();
                    }
                }));
        content.addView(row);
    }

    private static void addMap(final CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        // Map card (mockup): compact card, map on top, "Camp" chip as the
        // card's bottom row. No section header above it — the mockup
        // opens on the map.
        LinearLayout card = CodexWidgets.entryCard(ctx);
        IslandMapView map = new IslandMapView(ctx);
        map.setDiscovered(sim.island.discovered);
        map.setOnPlaceSelected(new IslandMapView.OnPlaceSelected() {
            @Override public void onPlace(Types.Place place) {
                nav.goPlace(place);
            }
        });
        // v1.8.11 (doc 4.3 mini map dots): survivors as status dots on
        // the map; tap a survivor dot to open that person, tap a place
        // cluster pin to open the roster filtered to that place.
        // CodexRoster.setPlaceFilter is the roster chunk's method.
        map.setSurvivors(sim.alivePeople(), sim);
        map.setOnSurvivorSelected(new IslandMapView.OnSurvivorSelected() {
            @Override public void onSurvivor(int personId) {
                nav.go(CodexNav.PAGE_PERSON, personId);
            }
        });
        map.setOnPlaceRosterSelected(new IslandMapView.OnPlaceRosterSelected() {
            @Override public void onPlaceRoster(Types.Place place) {
                CodexRoster.setPlaceFilter(place);
                nav.go(CodexNav.PAGE_ROSTER, 0);
            }
        });
        map.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.MAP_HEIGHT)));
        card.addView(map);
        TextView campChip = CodexWidgets.chip(ctx,
                "▲ Camp · " + (sim.island.fireLit ? "cooking fire lit" : "no cooking fire"));
        campChip.setTextColor(CodexTheme.ACCENT_EMBER);
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        chipParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        campChip.setLayoutParams(chipParams);
        card.addView(campChip);
        content.addView(card);
        addSmallText(content, "Tap a marker to open that place. "
                + "Places appear on the map only once the group discovers them.");

        // Survivor portrait pins: a strip under the map card (see class
        // doc). Each pin is labelled with the living person's current
        // place; the map keeps its own place markers.
        LinearLayout pins = new LinearLayout(ctx);
        pins.setOrientation(LinearLayout.HORIZONTAL);
        pins.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        for (final Person p : sim.alivePeople()) {
            LinearLayout pin = new LinearLayout(ctx);
            pin.setOrientation(LinearLayout.VERTICAL);
            pin.setGravity(Gravity.CENTER_HORIZONTAL);
            Bitmap portrait = null;
            try {
                portrait = nav.portraitFor(p.fullName());
            } catch (Exception ignored) {
                // No portrait: the glyph tile still shows name + place.
            }
            View portraitView = CodexWidgets.portraitOrGlyph(ctx, portrait,
                    CodexWidgets.PortraitState.NORMAL);
            portraitView.setContentDescription(p.fullName() + ", alive, health "
                    + (int) p.body.overallHealth() + "%");
            LinearLayout.LayoutParams portraitLp = new LinearLayout.LayoutParams(
                    CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_16),
                    CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_16));
            portraitView.setLayoutParams(portraitLp);
            portraitView.setClickable(true);
            portraitView.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.go(CodexNav.PAGE_PERSON, p.id);
                }
            });
            pin.addView(portraitView);
            TextView label = smallText(ctx, p.firstName + " · "
                    + pretty(p.location.name()));
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            pin.addView(label);
            pin.setClickable(true);
            pin.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.go(CodexNav.PAGE_PERSON, p.id);
                }
            });
            pins.addView(pin);
        }
        HorizontalScrollView pinScroll = new HorizontalScrollView(ctx);
        pinScroll.addView(pins);
        pinScroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(pinScroll);
    }

    private static void addKeyNumber(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        // Mockup: one huge serif "DAY 14" with wide tracking — the
        // display face is Fraunces (see CodexTheme.display).
        TextView day = new TextView(ctx);
        day.setText("DAY " + (sim.dayNumber() + 1));
        CodexTheme.setFace(day, CodexTheme.title(ctx));
        day.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DISPLAY);
        day.setTextColor(CodexTheme.TEXT_PRIMARY);
        day.setLetterSpacing(CodexTheme.LETTER_SPACING_DISPLAY);
        day.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(day);
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        chips.addView(CodexWidgets.chip(ctx, timeOfDayWord(sim)));
        chips.addView(CodexWidgets.chip(ctx, weatherWord(sim)));
        chips.addView(CodexWidgets.chip(ctx, Units.temp(sim.island.tempC)));
        chips.addView(CodexWidgets.chip(ctx, sim.aliveCount() + " alive"));
        content.addView(chips);
        addSmallText(content, islandDateLine(sim));
    }

    // ------------------------------------------------------------------- sheet

    /**
     * CAMP card (mockup): an entry card with the "CAMP" label inside,
     * then one label + right-aligned value + thin bar row per stock —
     * Food, Water, Shelter, Morale (doc 5.1). Values are the 0-100 bar
     * values, as in the mockup ("Food 58"); the raw counts live in the
     * "Fire, food &amp; water" infobox below, so nothing is lost.
     */
    private static void addCampTotalsCard(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        Island isl = sim.island;
        int alive = sim.aliveCount();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.sectionHeader(ctx, "Camp"));

        double meals = isl.totalMeals(sim.elapsedMinutes);
        int foodPct = alive == 0 ? 0 : (int) Math.min(CodexTheme.VITALS_MAX,
                Math.round(meals / alive * CodexTheme.VITALS_MAX
                        / FOOD_FULL_MEALS_PER_PERSON));
        card.addView(CodexWidgets.campBarRow(ctx, "Food",
                String.valueOf(foodPct), foodPct, CodexTheme.STAT_FOOD));

        double waterLitres = isl.storedWaterLitres(sim.elapsedMinutes);
        int waterPct = alive == 0 ? 0 : (int) Math.min(CodexTheme.VITALS_MAX,
                Math.round(waterLitres / alive * CodexTheme.VITALS_MAX
                        / WATER_FULL_LITRES_PER_PERSON));
        card.addView(CodexWidgets.campBarRow(ctx, "Water",
                String.valueOf(waterPct), waterPct, CodexTheme.STAT_WATER));

        // Shelter: shelter/lean-to count, full bar at one per living
        // person (same derivation as Food/Water above). Raw count is in
        // the "Fire, food & water" infobox ("Shelters: N built").
        int shelters = countStructures(isl, true);
        int shelterPct = alive == 0 ? 0 : (int) Math.min(CodexTheme.VITALS_MAX,
                Math.round((double) shelters / alive * CodexTheme.VITALS_MAX));
        card.addView(CodexWidgets.campBarRow(ctx, "Shelter",
                String.valueOf(shelterPct), shelterPct, CodexTheme.STAT_HEALTH));

        int moralePct = 0;
        if (alive > 0) {
            double total = 0;
            for (Person p : sim.alivePeople()) {
                total += p.mind.morale;
            }
            moralePct = (int) Math.round(total / alive);
        }
        card.addView(CodexWidgets.campBarRow(ctx, "Morale",
                String.valueOf(moralePct), moralePct, CodexTheme.STAT_ENERGY));
        content.addView(card);
    }

    /**
     * NEEDS ATTENTION card (mockup): an entry card with the label
     * inside, then one row per person who needs attention — a danger
     * dot + an italic serif line with the person's name in ember
     * ("Theo is dehydrated."). The name span is built locally (ember
     * ClickableSpan) rather than through nav.personLink, which paints
     * the platform link colour. Sorted by severity descending, then
     * lowest health first (same scoring as before); only the top
     * reason is worded, the rest lives on the person's page.
     */
    private static void addNeedsAttentionCard(final CodexNav nav, Sim sim,
            LinearLayout content) {
        Context ctx = nav.context();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.sectionHeader(ctx, "Needs attention"));
        List<Person> living = sim.alivePeople();
        List<Attention> attention = new ArrayList<>();
        for (Person p : living) {
            int score = 0;
            List<String> reasons = new ArrayList<>();
            int health = (int) p.body.overallHealth();
            if (health < 50) {
                score += 3;
                reasons.add("health " + health + "%");
            } else if (health < 70) {
                score += 2;
                reasons.add("health " + health + "%");
            } else if (health < 85) {
                score += 1;
                reasons.add("health " + health + "%");
            }
            int will = (int) p.mind.willToLive;
            if (will < 15) {
                score += 3;
                reasons.add("has given up");
            } else if (will < 30) {
                score += 2;
                reasons.add("will to live " + will);
            }
            if (p.body.thirst < 25) {
                score += 2;
                reasons.add("thirsty");
            }
            if (p.body.hunger < 25) {
                score += 2;
                reasons.add("hungry");
            }
            for (Disease.Infection inf : sim.disease.active) {
                if (inf.manifested && inf.personId == p.id) {
                    score += 2;
                    reasons.add("ill (" + pretty(inf.kind.name()) + ")");
                    break;
                }
            }
            for (int i = 0; i < p.body.conditions.size(); i++) {
                if (p.body.conditions.get(i).severity >= 50) {
                    score += 1;
                    reasons.add(p.worstConditionText());
                    break;
                }
            }
            if (score > 0) {
                attention.add(new Attention(p, score, health, reasons));
            }
        }
        // Sort by severity descending, then lowest health first.
        for (int i = 0; i < attention.size(); i++) {
            for (int j = i + 1; j < attention.size(); j++) {
                Attention a = attention.get(i);
                Attention b = attention.get(j);
                if (b.score > a.score
                        || (b.score == a.score && b.health < a.health)) {
                    attention.set(i, b);
                    attention.set(j, a);
                }
            }
        }
        if (attention.isEmpty()) {
            card.addView(bodyText(ctx, "No one needs attention right now."));
            content.addView(card);
            return;
        }
        for (final Attention a : attention) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.setPadding(0, CodexTheme.dp(ctx, CodexTheme.SPACE_4),
                    0, CodexTheme.dp(ctx, CodexTheme.SPACE_4));

            View dot = new View(ctx);
            android.graphics.drawable.GradientDrawable dotDrawable =
                    new android.graphics.drawable.GradientDrawable();
            dotDrawable.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dotDrawable.setColor(CodexTheme.STAT_DANGER);
            dot.setBackground(dotDrawable);
            int dotSize = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            LinearLayout.LayoutParams dotParams =
                    new LinearLayout.LayoutParams(dotSize, dotSize);
            dotParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            dotParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            dot.setLayoutParams(dotParams);
            row.addView(dot);

            String first = a.person.firstName;
            String sentence = attentionSentence(a.reasons);
            String full = first + " " + sentence;
            SpannableString ss = new SpannableString(full);
            final Person person = a.person;
            ss.setSpan(new ClickableSpan() {
                @Override public void onClick(View widget) {
                    nav.go(CodexNav.PAGE_PERSON, person.id);
                }

                @Override public void updateDrawState(TextPaint ds) {
                    ds.setColor(CodexTheme.ACCENT_EMBER);
                    ds.setUnderlineText(false);
                }
            }, 0, first.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView line = new TextView(ctx);
            line.setText(ss);
            CodexTheme.setFace(line, CodexTheme.journal(ctx));
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_JOURNAL);
            line.setTextColor(CodexTheme.TEXT_PRIMARY);
            line.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
            line.setMovementMethod(LinkMovementMethod.getInstance());
            line.setHighlightColor(android.graphics.Color.TRANSPARENT);
            line.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(line);
            card.addView(row);
        }
        content.addView(card);
    }

    /** Word the top attention reason as a journal sentence. */
    private static String attentionSentence(List<String> reasons) {
        if (reasons == null || reasons.isEmpty()) {
            return "needs attention.";
        }
        String top = reasons.get(0);
        if ("thirsty".equals(top)) {
            return "is dehydrated.";
        }
        if ("hungry".equals(top)) {
            return "is hungry.";
        }
        if ("has given up".equals(top)) {
            return "has given up.";
        }
        if (top.startsWith("health ")) {
            return "health is " + top.substring("health ".length()) + ".";
        }
        if (top.startsWith("will to live ")) {
            return "will to live is " + top.substring("will to live ".length()) + ".";
        }
        if (top.startsWith("ill (")) {
            return "is " + top + ".";
        }
        return "has " + top + ".";
    }

    private static void addSheetLog(CodexNav nav, Sim sim, LinearLayout content) {
        content.addView(CodexWidgets.sectionHeader(nav.context(), "Latest log"));
        addLogRows(nav, sim, content, sim.log.entries(), SHEET_LOG_LINES);
        content.addView(nav.link("See full log", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(CodexNav.PAGE_LOG, -1);
            }
        }));
    }

    // ------------------------------------------------- v1.8.11 glance (4.3)

    /**
     * Paused banner (doc 5.1 / 8.6): shown at the very top while the
     * sim is paused. "Resume" clears the flag and re-renders. The
     * pause mechanism itself lives in the settings chunk / SimStore;
     * this only reads the flag and offers Resume.
     */
    private static void addPausedBanner(final CodexNav nav, LinearLayout content) {
        final Context ctx = nav.context();
        content.addView(CodexWidgets.alertBanner(ctx,
                CodexWidgets.AlertSeverity.WARNING, "Sim paused", "Resume",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        CodexPrefs.setPaused(ctx, false);
                        nav.refresh();
                    }
                }));
    }

    /**
     * Status strip (doc 4.2 / 4.3): counts of every person by
     * CodexWidgets.statusFor — Good / Watch / Critical / Inactive
     * (Inactive counts the deceased, departed and missing). Tapping a
     * count filters the roster to that status and opens it.
     * CodexRoster.setStatusFilter is the roster chunk's method.
     */
    private static void addStatusStrip(final CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        int good = 0, watch = 0, critical = 0, inactive = 0;
        for (Person p : sim.people) {
            switch (CodexWidgets.statusFor(ctx, sim, p)) {
                case GOOD: good++; break;
                case WATCH: watch++; break;
                case CRITICAL: critical++; break;
                case INACTIVE: inactive++; break;
                default: break;
            }
        }
        content.addView(CodexWidgets.statusStrip(ctx, good, watch, critical,
                inactive, new CodexWidgets.StatusTapListener() {
                    @Override public void onStatusTap(CodexWidgets.Status s) {
                        CodexRoster.setStatusFilter(s);
                        nav.go(CodexNav.PAGE_ROSTER, 0);
                    }
                }));
    }

    /**
     * "Since you left" digest card (doc 4.3 / 5.1): the 3-5 most
     * important log lines since {@code sim.lastSeenMinute} (the
     * persisted engine field — never the wall-clock lastViewedMs).
     * Shown only when the pref allows it, lastSeenMinute is set, the
     * card was not already dismissed for this lastSeenMinute, and at
     * least one visible entry exists. Items are verbatim log lines
     * rendered by the same renderer as "Latest log" (person names
     * linked), so the uniqueness rule holds. The full-prose "While you
     * were away" section stays below the fold, unchanged.
     */
    private static void addSinceYouLeftCard(final CodexNav nav, Sim sim,
            LinearLayout content) {
        final Context ctx = nav.context();
        if (!CodexPrefs.isSinceYouLeftShown(ctx)) {
            return;
        }
        final long lastSeen = sim.lastSeenMinute;
        if (lastSeen <= 0) {
            return;
        }
        SharedPreferences prefs = ctx.getSharedPreferences(
                CodexPrefs.PREFS_NAME, Context.MODE_PRIVATE);
        if (lastSeen <= prefs.getLong(SYL_DISMISSED_KEY, 0L)) {
            return;
        }
        List<EventLog.Entry> ranked = rankDigestEntries(sim, sim.log.since(lastSeen));
        if (ranked.isEmpty()) {
            return;
        }
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.sectionHeader(ctx, "Since you left"));
        for (EventLog.Entry e : ranked) {
            renderOneLogEntry(nav, sim, card, e);
        }
        card.addView(CodexWidgets.chip(ctx, "Dismiss", new View.OnClickListener() {
            @Override public void onClick(View v) {
                ctx.getSharedPreferences(CodexPrefs.PREFS_NAME,
                        Context.MODE_PRIVATE).edit()
                        .putLong(SYL_DISMISSED_KEY, lastSeen).apply();
                nav.refresh();
            }
        }));
        content.addView(card);
    }

    /**
     * Digest ranking (doc 4.3 / 5.7: rank by severity, then recency).
     * MainActivity.buildAwaySummary is private to MainActivity, so it
     * cannot be reused here; this mirrors the engine ranking in
     * {@code Sim.summarizeEntries} instead: headline categories first
     * (death / departure, birth, discovery / milestone / faction),
     * then health with serious problems first, then food / water /
     * shelter / weather / fire, then everything else — most recent
     * first within each tier. Sleep-incoherent waking entries are
     * skipped, as in addLogRows. Returns at most SYL_MAX_ITEMS.
     */
    private static List<EventLog.Entry> rankDigestEntries(Sim sim,
            List<EventLog.Entry> since) {
        List<DigestEntry> scored = new ArrayList<>();
        for (EventLog.Entry e : since) {
            if (!Aliveness.isWakingEntryVisible(sim, e)) {
                continue;
            }
            scored.add(new DigestEntry(e, digestTier(e)));
        }
        // Sort by tier ascending, then minute descending (simple
        // selection sort, matching this file's existing sort style).
        for (int i = 0; i < scored.size(); i++) {
            for (int j = i + 1; j < scored.size(); j++) {
                DigestEntry a = scored.get(i);
                DigestEntry b = scored.get(j);
                if (b.tier < a.tier
                        || (b.tier == a.tier && b.entry.minute > a.entry.minute)
                        || (b.tier == a.tier && b.entry.minute == a.entry.minute
                                && b.serious && !a.serious)) {
                    scored.set(i, b);
                    scored.set(j, a);
                }
            }
        }
        List<EventLog.Entry> out = new ArrayList<>();
        for (int i = 0; i < scored.size() && out.size() < SYL_MAX_ITEMS; i++) {
            out.add(scored.get(i).entry);
        }
        return out;
    }

    /** Severity tier for one digest entry (see rankDigestEntries). */
    private static int digestTier(EventLog.Entry e) {
        if (EventLog.DEATH.equals(e.category)
                || EventLog.DEPARTURE.equals(e.category)) {
            return 0;
        }
        if (EventLog.BIRTH.equals(e.category)) {
            return 1;
        }
        if (EventLog.DISCOVERY.equals(e.category)
                || EventLog.MILESTONE.equals(e.category)
                || EventLog.FACTION.equals(e.category)) {
            return 2;
        }
        if (EventLog.HEALTH.equals(e.category)) {
            return 3;
        }
        if (EventLog.FOOD.equals(e.category) || EventLog.WATER.equals(e.category)
                || EventLog.SHELTER.equals(e.category)
                || EventLog.WEATHER.equals(e.category)
                || EventLog.FIRE.equals(e.category)) {
            return 4;
        }
        return 5;
    }

    /**
     * Mirrors {@code Sim.seriousHealth} (private there): does a health
     * entry describe a real problem rather than recovery?
     */
    private static boolean seriousHealthEntry(String text) {
        if (text == null) {
            return false;
        }
        String low = text.toLowerCase(Locale.US);
        return low.contains("infection") || low.contains("broken")
                || low.contains("fracture") || low.contains("fever")
                || low.contains("collapsed") || low.contains("bitten")
                || low.contains("burn") || low.contains("died")
                || low.contains("poisoning") || low.contains("asthma")
                || low.contains("toothache") || low.contains("wound");
    }

    /**
     * Pinned shelf (doc 4.4): the pages in the "pinned_keys" pref —
     * the same SharedPreferences file and key CodexSurvivor.addActions
     * stores pins under — as a horizontal row of chips after
     * Since-you-left. Tapping a chip navigates to that page, parsed
     * the same way the "Watched pages" section parses its keys
     * ("home", "person:N", "place:NAME", "faction:N", "tool:N",
     * "food", "camp", "log", "escape", "knowledge", "past", "works",
     * "play", "mind", "sky", "arrivals", "ecology", "civilization", "sacred",
     * "newpeople", "war", "sea-sky", "invisible", "archive", "world-moving-on").
     * Stale keys are skipped silently. The "Watched pages" section
     * below is kept as well.
     */
    private static void addPinnedShelf(final CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        SharedPreferences prefs = ctx.getSharedPreferences(
                UI_PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> keys = prefs.getStringSet(PINNED_KEYS, null);
        if (keys == null || keys.isEmpty()) {
            return;
        }
        List<WatchedPage> rows = new ArrayList<>();
        for (String key : keys) {
            WatchedPage row = resolvePinnedKey(nav, sim, key);
            if (row != null) {
                rows.add(row);
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        content.addView(CodexWidgets.sectionHeader(ctx, "Pinned"));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        for (final WatchedPage page : rows) {
            if (page.kind == CodexNav.PAGE_PLACE) {
                final Types.Place place = Types.Place.values()[page.id];
                row.addView(CodexWidgets.chip(ctx, page.label,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                nav.goPlace(place);
                            }
                        }));
            } else {
                row.addView(CodexWidgets.chip(ctx, page.label,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                nav.go(page.kind, page.id);
                            }
                        }));
            }
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(row);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(scroll);
    }

    /**
     * Parse one pinned key into its page, mirroring addWatchedSection's
     * key space. Returns null for unknown or stale keys.
     */
    private static WatchedPage resolvePinnedKey(CodexNav nav, Sim sim, String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        if ("home".equals(key)) {
            return new WatchedPage("Castaway Island", CodexNav.PAGE_HOME, -1);
        }
        if (key.startsWith("person:")) {
            try {
                int id = Integer.parseInt(key.substring("person:".length()));
                Person p = sim.getPerson(id);
                if (p == null) {
                    return null;
                }
                return new WatchedPage(p.fullName(), CodexNav.PAGE_PERSON, id);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        if (key.startsWith("place:")) {
            try {
                Types.Place place = Types.Place.valueOf(
                        key.substring("place:".length()));
                return new WatchedPage(pretty(place.name()),
                        CodexNav.PAGE_PLACE, place.ordinal());
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        if (key.startsWith("faction:")) {
            try {
                int id = Integer.parseInt(key.substring("faction:".length()));
                for (Faction f : sim.factions) {
                    if (f.id == id) {
                        return new WatchedPage(f.name, CodexNav.PAGE_FACTION, id);
                    }
                }
                return null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        if (key.startsWith("tool:")) {
            try {
                int i = Integer.parseInt(key.substring("tool:".length()));
                if (i < 0 || i >= sim.island.tools.size()) {
                    return null;
                }
                return new WatchedPage(
                        pretty(sim.island.tools.get(i).type.name()),
                        CodexNav.PAGE_TOOL, i);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        if ("food".equals(key)) {
            return new WatchedPage("Food stores", CodexNav.PAGE_FOOD, -1);
        }
        if ("camp".equals(key)) {
            return new WatchedPage("The camp", CodexNav.PAGE_CAMP, -1);
        }
        if ("log".equals(key)) {
            return new WatchedPage("The log", CodexNav.PAGE_LOG, -1);
        }
        if ("escape".equals(key)) {
            return new WatchedPage("Leaving the island", CodexNav.PAGE_ESCAPE, -1);
        }
        if ("knowledge".equals(key)) {
            return new WatchedPage("What they know", CodexNav.PAGE_KNOWLEDGE, -1);
        }
        if ("past".equals(key)) {
            return new WatchedPage("The island's past", CodexNav.PAGE_PAST, -1);
        }
        if ("works".equals(key)) {
            return new WatchedPage("Great works", CodexNav.PAGE_WORKS, -1);
        }
        if ("play".equals(key)) {
            return new WatchedPage("Play", CodexNav.PAGE_PLAY, -1);
        }
        if ("mind".equals(key)) {
            return new WatchedPage("Mind's depths", CodexNav.PAGE_MIND, -1);
        }
        if ("sky".equals(key)) {
            return new WatchedPage("Sky and deep time", CodexNav.PAGE_SKY, -1);
        }
        if ("arrivals".equals(key)) {
            return new WatchedPage("Other people arriving", CodexNav.PAGE_ARRIVALS, -1);
        }
        if ("ecology".equals(key)) {
            return new WatchedPage("Ecology as a web", CodexNav.PAGE_ECOLOGY, -1);
        }
        if ("civilization".equals(key)) {
            return new WatchedPage(
                    "Civilization — laws, market, and the common store",
                    CodexNav.PAGE_CIVILIZATION, -1);
        }
        if ("sacred".equals(key)) {
            return new WatchedPage(
                    "Sacred objects — things the camp keeps as sacred",
                    CodexNav.PAGE_SACRED, -1);
        }
        if ("newpeople".equals(key)) {
            return new WatchedPage(
                    "The new people — the last founder, and the island-born",
                    CodexNav.PAGE_NEW_PEOPLE, -1);
        }
        if ("war".equals(key)) {
            return new WatchedPage(
                    "War and the shadow — disputes, trials, and raiders",
                    CodexNav.PAGE_WAR_SHADOW, -1);
        }
        if ("sea-sky".equals(key)) {
            return new WatchedPage(
                    "The deep sea and the sky — wrecks, strange stars, and eclipses written down",
                    CodexNav.PAGE_SEA_SKY, -1);
        }
        if ("invisible".equals(key)) {
            return new WatchedPage(
                    "The invisible world — vectors, spirits, and what they learn",
                    CodexNav.PAGE_INVISIBLE, -1);
        }
        if ("archive".equals(key)) {
            return new WatchedPage(
                    "The archive — the law tablets, the chronicle, the maps",
                    CodexNav.PAGE_ARCHIVE, -1);
        }
        if ("world-moving-on".equals(key)) {
            return new WatchedPage(
                    "The world moving on — mainland news, passing ships, and the island aging",
                    CodexNav.PAGE_WORLD_MOVING_ON, -1);
        }
        if ("food-preserving".equals(key)) {
            return new WatchedPage(
                    "Food preserving — smoking, caching, and the stores that last",
                    CodexNav.PAGE_FOOD_PRESERVING, -1);
        }
        if ("fire-keeping".equals(key)) {
            return new WatchedPage(
                    "Fire keeping — banked embers, the keeper, and starting over",
                    CodexNav.PAGE_FIRE_KEEPING, -1);
        }
        return null;
    }

    /**
     * Stats entry point (doc 5.10): a card with a "Stats" chip after
     * the CAMP card, opening the Stats dashboard (PAGE_STATS = 104,
     * added by the shell chunk). Placed here rather than in the
     * system-links area so it sits with the other glance cards.
     */
    private static void addStatsEntry(final CodexNav nav, LinearLayout content) {
        Context ctx = nav.context();
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(CodexWidgets.chip(ctx, "Stats", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(PAGE_STATS, 0);
            }
        }));
        content.addView(card);
    }

    // ------------------------------------------------------- below the sheet

    private static void addRightNowSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Right now"));
        List<Person> living = sim.alivePeople();
        if (living.isEmpty()) {
            addBodyText(content, "No one is left alive on the island.");
            return;
        }
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (final Person p : living) {
            String sentence = Aliveness.activitySentence(sim, p);
            if (sentence == null || sentence.isEmpty()) {
                sentence = "is here on the island.";
            } else {
                // v1.8.9: the sentence already starts with the first
                // name ("Frank is fetching water, humming while he
                // works") and the full-name link precedes it — strip
                // the leading first name so the line does not read
                // "Frank Delgado Frank is fetching water...". Same
                // class as the v1.8.2 log fix (CodexLog
                // startsWithName). Every activity variant starts with
                // name + verb (Aliveness), so no possessive lead
                // ("Frank's ...") can occur here.
                String prefix = p.firstName + " ";
                if (sentence.startsWith(prefix)) {
                    sentence = sentence.substring(prefix.length());
                }
            }
            List<CodexWidgets.LogLink> links = new ArrayList<>();
            links.add(new CodexWidgets.LogLink(p.fullName(),
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_PERSON, p.id);
                        }
                    }));
            card.addView(CodexWidgets.logLine(ctx, "Now",
                    p.fullName() + " " + sentence, CodexTheme.TEXT_MUTED, links));
        }
        content.addView(card);
    }

    private static void addAwayOrWelcome(CodexNav nav, LinearLayout content,
            String awaySummary) {
        Context ctx = nav.context();
        if (awaySummary != null) {
            content.addView(CodexWidgets.sectionHeader(ctx, "While you were away"));
            addBodyText(content, awaySummary);
        } else {
            content.addView(CodexWidgets.sectionHeader(ctx, "Welcome to the island"));
            addBodyText(content, "Ten people woke on a beach they do not know. "
                    + "The boat is gone. This wiki follows them in real time — "
                    + "one real minute is one minute on the island — even while "
                    + "the app is closed. Tap any name to open that person's page.");
        }
    }

    private static void addExtinctionSection(CodexNav nav, Sim sim, LinearLayout content) {
        if (sim.aliveCount() != 0) {
            return;
        }
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "No one is left alive"));
        content.addView(CodexWidgets.alertBanner(ctx,
                CodexWidgets.AlertSeverity.CRITICAL, "No one is left alive.",
                (CodexWidgets.AlertAction) null));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(bodyText(ctx, sim.islandPast.emptyIslandSummary(sim)));
        content.addView(card);
        content.addView(nav.link(
                "The island's past — ruins, old bones, and the wreck's story",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_PAST, -1);
                    }
                }));
        content.addView(nav.link("Read the log — it is still being written",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_LOG, -1);
                    }
                }));
    }

    private static void addPictureLinkCard(CodexNav nav, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Island pictures"));
        SharedPreferences prefs = ctx.getSharedPreferences(
                DRIVE_PREFS, Context.MODE_PRIVATE);
        String treeUri = prefs.getString(DRIVE_KEY_TREE_URI, null);
        String error = prefs.getString(DRIVE_KEY_LAST_ERROR, null);
        if (treeUri == null || treeUri.isEmpty()) {
            // Never linked (inventory 68).
            addBodyText(content, "When the island needs a picture it does not "
                    + "have yet — a baby's portrait, a new place, a new thing — "
                    + "Muse draws it and sends it through your Drive folder. "
                    + "Link the Castaway Builds folder once and new pictures "
                    + "appear automatically.");
            if (error != null) {
                addSmallText(content, error);
            }
            content.addView(nav.link("Link Drive folder", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.linkDriveFolder();
                }
            }));
            return;
        }
        if (isDrivePermissionLost(ctx, treeUri)) {
            // Link lost (inventory 69).
            content.addView(CodexWidgets.alertBanner(ctx,
                    CodexWidgets.AlertSeverity.WARNING,
                    "The Drive folder link was lost — the folder permission is gone. "
                            + "Tap to re-link the folder and pictures will keep arriving.",
                    "Re-link Drive folder", new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.linkDriveFolder();
                        }
                    }));
            return;
        }
        if (error != null) {
            // Error state (inventory 70).
            addBodyText(content, error);
            content.addView(nav.link("Try syncing again", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.syncPicturesNow();
                }
            }));
            return;
        }
        // Linked and quiet (inventory 71): one small line, not a card.
        long lastSync = prefs.getLong(DRIVE_KEY_LAST_SYNC_MS, 0L);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView line = smallText(ctx, "Island pictures: linked"
                + (lastSync > 0 ? " · last sync " + fmtDateTime(lastSync)
                        : " · not synced yet")
                + " — new pictures arrive automatically. ");
        row.addView(line);
        row.addView(nav.link("Sync now", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.syncPicturesNow();
            }
        }));
        content.addView(row);
    }

    private static boolean isDrivePermissionLost(Context ctx, String treeUriString) {
        try {
            Uri uri = Uri.parse(treeUriString);
            for (UriPermission p : ctx.getContentResolver().getPersistedUriPermissions()) {
                if (uri.equals(p.getUri()) && p.isReadPermission()
                        && p.isWritePermission()) {
                    return false;
                }
            }
        } catch (Exception ignored) {
            // Permission state unreadable: treat as lost, as DriveLink does.
        }
        return true;
    }

    private static void addWeatherSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        Island isl = sim.island;
        content.addView(CodexWidgets.sectionHeader(ctx, "Weather"));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        WeatherIconView icon = new WeatherIconView(ctx);
        icon.setWeather(isl.storm, isl.rainMmPerHour, sim.isNight());
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_24),
                CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_24));
        iconLp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        icon.setLayoutParams(iconLp);
        row.addView(icon);
        String weather = Units.temp(isl.tempC) + " · humidity " + (int) isl.humidity + "%"
                + " · wind " + Units.wind(isl.windKmh)
                + (isl.rainMmPerHour > 0.2
                        ? " · raining " + Units.rainPerHour(isl.rainMmPerHour) : " · dry")
                + (isl.storm ? " · STORM" : "");
        TextView weatherView = bodyText(ctx, weather);
        weatherView.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(weatherView);
        content.addView(row);
    }

    private static void addIslandTodayCard(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "The island today"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(bodyText(ctx, Calendar.todaySummary(sim)));
        card.addView(bodyText(ctx, Tides.summary(sim)));
        card.addView(bodyText(ctx, Moon.summary(sim)));
        card.addView(bodyText(ctx, Ocean.summary(sim)));
        card.addView(bodyText(ctx, Macro.uvSummary(sim)));
        card.addView(bodyText(ctx, Macro.climateSummary(sim)));
        card.addView(bodyText(ctx, Macro.volcanoSummary(sim)));
        card.addView(bodyText(ctx, Climate.summary(sim)));
        card.addView(bodyText(ctx, OutsideWorld.summary(sim)));
        card.addView(bodyText(ctx, Escape.escapeSummary(sim)));
        card.addView(bodyText(ctx, sim.knowledge.knowledgeSummary(sim)));
        card.addView(bodyText(ctx, Generations.summary(sim)));
        String customsLine = customsSummary(sim);
        if (customsLine != null) {
            card.addView(bodyText(ctx, customsLine));
        }
        // One line per system, only when it says something (inventory 86).
        if (Sim.V17_G2_FAITH_ART) {
            addFrontLineIfAny(card, sim.faithArt.frontLine(sim));
        }
        addFrontLineIfAny(card, sim.livelihood.frontLine(sim));
        addFrontLineIfAny(card, sim.islandPast.frontLine(sim));
        if (Sim.V17_G5_NIGHT_SENSES) {
            addFrontLineIfAny(card, sim.nightSenses.frontLine(sim));
        }
        if (Sim.V17_G6_LOVE_GRIEF_POWER) {
            addFrontLineIfAny(card, sim.loveGriefPower.frontLine(sim));
        }
        if (Sim.V17_G7_BEYOND_ISLAND) {
            addFrontLineIfAny(card, sim.beyondIsland.frontLine(sim));
        }
        if (Sim.V18_G7_GREAT_WORKS) {
            addFrontLineIfAny(card, sim.greatWorks.frontLine(sim));
        }
        if (Sim.V18_G6_PLAY) {
            addFrontLineIfAny(card, sim.play.frontLine(sim));
        }
        if (Sim.V18_G5_MIND_DEPTHS) {
            addFrontLineIfAny(card, sim.mindDepths.frontLine(sim));
        }
        if (Sim.V18_G2_SKY_TIME) {
            addFrontLineIfAny(card, sim.skyTime.frontLine(sim));
        }
        if (Sim.V18_G3_ARRIVALS) {
            addFrontLineIfAny(card, sim.arrivals.frontLine(sim));
        }
        if (Sim.V18_G4_ECOLOGY) {
            addFrontLineIfAny(card, sim.ecology.frontLine(sim));
        }
        if (Sim.V18_G1_CIVILIZATION) {
            addFrontLineIfAny(card, sim.civilization.frontLine(sim));
        }
        if (Sim.V19_G1_SACRED) {
            addFrontLineIfAny(card, sim.sacredObjects.frontLine(sim));
        }
        if (Sim.V19_G2_NEW_PEOPLE) {
            addFrontLineIfAny(card, sim.newPeople.frontLine(sim));
        }
        if (Sim.V19_G3_WAR_SHADOW) {
            addFrontLineIfAny(card, sim.warShadow.frontLine(sim));
        }
        if (Sim.V19_G4_SEA_SKY) {
            addFrontLineIfAny(card, sim.seaSky.frontLine(sim));
        }
        if (Sim.V19_G5_INVISIBLE) {
            addFrontLineIfAny(card, sim.invisibleWorld.frontLine(sim));
        }
        if (Sim.V19_G6_ARCHIVE) {
            addFrontLineIfAny(card, sim.archive.frontLine(sim));
        }
        if (Sim.V19_G7_WORLD_ON) {
            addFrontLineIfAny(card, sim.worldMovingOn.frontLine(sim));
        }
        if (Sim.VLONG_L3_TREATMENT) {
            addFrontLineIfAny(card, sim.treatment.frontLine(sim));
        }
        if (Sim.VLONG_L4_PAIRS) {
            addFrontLineIfAny(card, sim.pairFormation.frontLine(sim));
        }
        content.addView(card);
    }

    private static void addSystemLinks(CodexNav nav, LinearLayout content) {
        addPageLink(nav, content,
                "Leaving the island — the raft, the signal fire, the SOS",
                CodexNav.PAGE_ESCAPE);
        addPageLink(nav, content,
                "What they know — crafts, books, and what has been lost",
                CodexNav.PAGE_KNOWLEDGE);
        if (Sim.V17_G7_BEYOND_ISLAND) {
            addPageLink(nav, content,
                    "The far island — another island on the horizon, and the canoes that reach it",
                    CodexNav.PAGE_BEYOND);
        }
        addPageLink(nav, content,
                "The island's past — ruins, old bones, and the wreck's story",
                CodexNav.PAGE_PAST);
        if (Sim.V18_G7_GREAT_WORKS) {
            addPageLink(nav, content,
                    "Great works — the wall, the temple, the chronicle, and the things no one person finishes",
                    CodexNav.PAGE_WORKS);
        }
        if (Sim.V18_G6_PLAY) {
            addPageLink(nav, content,
                    "Play — the games they invent, the contests, the pranks, and the quiet moments",
                    CodexNav.PAGE_PLAY);
        }
        if (Sim.V18_G5_MIND_DEPTHS) {
            addPageLink(nav, content,
                    "Mind's depths — what the island does to a person's mind, and what they make of it",
                    CodexNav.PAGE_MIND);
        }
        if (Sim.V18_G2_SKY_TIME) {
            addPageLink(nav, content,
                    "Sky and deep time — eclipses, comets, solstices, the sea's slow rise, and steering by the stars",
                    CodexNav.PAGE_SKY);
        }
        if (Sim.V18_G3_ARRIVALS) {
            addPageLink(nav, content,
                    "Other people arriving — shipwreck survivors, fishing boats, research vessels, a missionary, and the ship that can take them home",
                    CodexNav.PAGE_ARRIVALS);
        }
        if (Sim.V18_G4_ECOLOGY) {
            addPageLink(nav, content,
                    "Ecology as a web — rats in the stores, reef bleaching, turtles, a beached whale, and the forest growing back",
                    CodexNav.PAGE_ECOLOGY);
        }
        if (Sim.V18_G1_CIVILIZATION) {
            addPageLink(nav, content,
                    "Civilization — written laws, shell money, market day, the school, the common store, and treaties",
                    CodexNav.PAGE_CIVILIZATION);
        }
        if (Sim.V19_G1_SACRED) {
            addPageLink(nav, content,
                    "Sacred objects — things the camp keeps as sacred: found, made, fought over, and passed on",
                    CodexNav.PAGE_SACRED);
        }
        if (Sim.V19_G2_NEW_PEOPLE) {
            addPageLink(nav, content,
                    "The new people — the last founder, the founders gone, the colony's own name, and the island-born coming of age",
                    CodexNav.PAGE_NEW_PEOPLE);
        }
        if (Sim.V19_G3_WAR_SHADOW) {
            addPageLink(nav, content,
                    "War and the shadow — quarrels that go to trial, tribute resented, and raiders from the sea",
                    CodexNav.PAGE_WAR_SHADOW);
        }
        if (Sim.V19_G4_SEA_SKY) {
            addPageLink(nav, content,
                    "The deep sea and the sky — whale spouts, deep wrecks and the dives into them, strange catches, strange stars, and eclipses written down",
                    CodexNav.PAGE_SEA_SKY);
        }
        if (Sim.V19_G7_WORLD_ON) {
            addPageLink(nav, content,
                    "The world moving on — mainland news heard as hearsay, ships that pass without stopping, and the island aging",
                    CodexNav.PAGE_WORLD_MOVING_ON);
        }
        if (Sim.VLONG_L1_PRESERVE) {
            addPageLink(nav, content,
                    "Food preserving — smoking fish and meat over the fire, caching food in the cool dark of the cave, and the stores that last through lean seasons",
                    CodexNav.PAGE_FOOD_PRESERVING);
        }
        if (Sim.VLONG_L2_FIREKEEP) {
            addPageLink(nav, content,
                    "Fire keeping — banking embers in ash and clay, the fire keeper's duty, carrying fire to the signal fire, and starting over when the fire is lost",
                    CodexNav.PAGE_FIRE_KEEPING);
        }
    }

    private static void addPageLink(final CodexNav nav, LinearLayout content,
            String text, final int page) {
        content.addView(nav.link(text, new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(page, -1);
            }
        }));
    }

    private static void addNightSection(CodexNav nav, Sim sim, LinearLayout content) {
        if (!Sim.V17_G5_NIGHT_SENSES) {
            return;
        }
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Night"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(bodyText(ctx, sim.nightSenses.nightSummary(sim)));
        content.addView(card);
    }

    private static void addWhosAliveSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx,
                "Who's alive — " + sim.aliveCount() + " of " + sim.people.size()));
        List<Person> living = sim.alivePeople();
        if (living.isEmpty()) {
            addBodyText(content, "No one is left alive on the island.");
            return;
        }
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (Person p : living) {
            card.addView(personActivityRow(nav, sim, p));
        }
        content.addView(card);
    }

    /** One flowing line: person link — activity detail at place link. */
    private static TextView personActivityRow(final CodexNav nav, Sim sim, final Person p) {
        Context ctx = nav.context();
        String detail = p.activityDetail != null && !p.activityDetail.isEmpty()
                ? p.activityDetail
                : pretty(p.activity.name()).toLowerCase(Locale.US);
        if (detail.endsWith(".")) {
            detail = detail.substring(0, detail.length() - 1);
        }
        final String place = pretty(p.location.name());
        String full = p.fullName() + " — " + detail + " at " + place;
        SpannableString ss = new SpannableString(full);
        addLinkSpan(ss, 0, p.fullName().length(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(CodexNav.PAGE_PERSON, p.id);
            }
        });
        addLinkSpan(ss, full.length() - place.length(), full.length(),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.goPlace(p.location);
                    }
                });
        TextView tv = bodyText(ctx, "");
        tv.setText(ss);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(android.graphics.Color.TRANSPARENT);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static void addRememberedSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        List<Person> dead = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive) {
                dead.add(p);
            }
        }
        if (dead.isEmpty()) {
            return;
        }
        content.addView(CodexWidgets.sectionHeader(ctx, "Remembered"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (Person p : dead) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(nav.personLink(p));
            String suffix;
            if (p.departed) {
                suffix = " — sailed away day "
                        + (p.departedMinute / Sim.DAY_MINUTES + 1) + " (fate unknown)";
            } else {
                suffix = " — died day " + (p.deathMinute / Sim.DAY_MINUTES + 1)
                        + " (" + pretty(p.deathCause == null
                                ? "UNKNOWN" : p.deathCause.name()) + ")";
            }
            row.addView(smallText(ctx, suffix));
            card.addView(row);
        }
        content.addView(card);
    }

    private static void addCampCard(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        Island isl = sim.island;
        content.addView(CodexWidgets.sectionHeader(ctx, "Fire, food & water"));
        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        rows.add(new CodexWidgets.InfoRow("Fire", isl.fireLit
                ? Fire.fireSummary(sim) + " · fuel " + (int) isl.fireFuel + "% · intensity "
                        + (int) isl.fireIntensity + "% · " + Escape.signalSummary(sim)
                : "Cooking fire out — starting over means starting from nothing · " + Escape.signalSummary(sim)));
        rows.add(new CodexWidgets.InfoRow("Water", sim.water.summary(sim)));
        // v1.8.12 W5 (deep gap 15): the stream's own flow, next to the
        // stored gallons — "0.1 gal stored" is not a false alarm while
        // the stream still runs, and a low stream is visible here.
        rows.add(new CodexWidgets.InfoRow("Stream", sim.water.streamLine(sim)));
        rows.add(new CodexWidgets.InfoRow("Sanitation", sim.sanitation.summary()));
        StringBuilder ill = new StringBuilder();
        for (Disease.Infection inf : sim.disease.active) {
            if (!inf.manifested) {
                continue;
            }
            Person sick = sim.getPerson(inf.personId);
            if (sick == null || !sick.alive) {
                continue;
            }
            if (ill.length() > 0) {
                ill.append(", ");
            }
            ill.append(sick.firstName).append(" (").append(pretty(inf.kind.name()))
                    .append(")");
        }
        rows.add(new CodexWidgets.InfoRow("Sickness",
                ill.length() == 0 ? "No one is ill." : ill.toString()));
        rows.add(new CodexWidgets.InfoRow("Food in store",
                (int) isl.totalMeals(sim.elapsedMinutes) + " meals"));
        rows.add(new CodexWidgets.InfoRow("Water in store",
                Units.gallons(isl.storedWaterLitres(sim.elapsedMinutes))));
        rows.add(new CodexWidgets.InfoRow("Salvage left",
                isl.salvageMealsLeft + " meals · "
                        + Units.gallons(isl.salvageWaterLitresLeft)));
        rows.add(new CodexWidgets.InfoRow("Shelters",
                String.valueOf(countStructures(isl, true)) + " built"));
        rows.add(new CodexWidgets.InfoRow("Tools",
                String.valueOf(isl.tools.size()) + " made or salvaged"));
        content.addView(CodexWidgets.infobox(ctx, rows));
        content.addView(nav.link("Open the camp — structures, tools & food stores",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_CAMP, -1);
                    }
                }));
    }

    private static void addFactionsSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        List<Faction> active = new ArrayList<>();
        for (Faction f : sim.factions) {
            if (f.active) {
                active.add(f);
            }
        }
        if (active.isEmpty()) {
            return;
        }
        content.addView(CodexWidgets.sectionHeader(ctx, "Factions"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        for (Faction f : active) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(nav.factionLink(f));
            row.addView(smallText(ctx, " — " + f.memberIds.size() + " members"));
            card.addView(row);
        }
        content.addView(card);
    }

    private static void addPlacesSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Places"));
        LinearLayout card = CodexWidgets.entryCard(ctx);
        List<Person> living = sim.alivePeople();
        for (Types.Place place : Types.Place.values()) {
            if (!sim.island.isDiscovered(place)) {
                continue;
            }
            int here = 0;
            for (Person p : living) {
                if (p.location == place) {
                    here++;
                }
            }
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(nav.placeLink(place));
            row.addView(smallText(ctx, " — " + here + " here now"));
            card.addView(row);
        }
        content.addView(card);
    }

    private static void addRecentLogSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Recently on the island"));
        addLogRows(nav, sim, content, sim.log.entries(), RECENT_LOG_LINES);
        content.addView(nav.link(
                "Read the full log (" + sim.log.size() + " entries)",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_LOG, -1);
                    }
                }));
    }

    private static void addWatchedSection(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        // CodexNav has no watched-keys list, so enumerate the same key
        // space addWatchedSection uses (home, person:id, place:NAME,
        // faction:id, tool:idx, food, camp, log, escape, knowledge,
        // past, works, play, mind, sky, arrivals, ecology) and keep the
        // ones nav reports watched. Stale keys are skipped silently.
        // Order is fixed (home, people, places, factions, tools, pages)
        // instead of the old HashSet order.
        List<WatchedPage> rows = new ArrayList<>();
        if (nav.isWatched("home")) {
            rows.add(new WatchedPage("Castaway Island", CodexNav.PAGE_HOME, -1));
        }
        for (Person p : sim.people) {
            if (nav.isWatched("person:" + p.id)) {
                rows.add(new WatchedPage(p.fullName(), CodexNav.PAGE_PERSON, p.id));
            }
        }
        for (Types.Place place : Types.Place.values()) {
            if (nav.isWatched("place:" + place.name())) {
                rows.add(new WatchedPage(pretty(place.name()), CodexNav.PAGE_PLACE,
                        place.ordinal()));
            }
        }
        for (Faction f : sim.factions) {
            if (nav.isWatched("faction:" + f.id)) {
                rows.add(new WatchedPage(f.name, CodexNav.PAGE_FACTION, f.id));
            }
        }
        for (int i = 0; i < sim.island.tools.size(); i++) {
            if (nav.isWatched("tool:" + i)) {
                rows.add(new WatchedPage(
                        pretty(sim.island.tools.get(i).type.name()),
                        CodexNav.PAGE_TOOL, i));
            }
        }
        addWatchedFixed(nav, rows, "food", "Food stores", CodexNav.PAGE_FOOD);
        addWatchedFixed(nav, rows, "camp", "The camp", CodexNav.PAGE_CAMP);
        addWatchedFixed(nav, rows, "log", "The log", CodexNav.PAGE_LOG);
        addWatchedFixed(nav, rows, "escape", "Leaving the island", CodexNav.PAGE_ESCAPE);
        addWatchedFixed(nav, rows, "knowledge", "What they know", CodexNav.PAGE_KNOWLEDGE);
        addWatchedFixed(nav, rows, "past", "The island's past", CodexNav.PAGE_PAST);
        addWatchedFixed(nav, rows, "works", "Great works", CodexNav.PAGE_WORKS);
        addWatchedFixed(nav, rows, "play", "Play", CodexNav.PAGE_PLAY);
        addWatchedFixed(nav, rows, "mind", "Mind's depths", CodexNav.PAGE_MIND);
        addWatchedFixed(nav, rows, "sky", "Sky and deep time", CodexNav.PAGE_SKY);
        addWatchedFixed(nav, rows, "arrivals", "Other people arriving",
                CodexNav.PAGE_ARRIVALS);
        addWatchedFixed(nav, rows, "ecology", "Ecology as a web", CodexNav.PAGE_ECOLOGY);
        addWatchedFixed(nav, rows, "civilization", "Civilization — laws, market, and the common store",
                CodexNav.PAGE_CIVILIZATION);
        addWatchedFixed(nav, rows, "sacred", "Sacred objects — things the camp keeps as sacred",
                CodexNav.PAGE_SACRED);
        addWatchedFixed(nav, rows, "newpeople", "The new people — the last founder, and the island-born",
                CodexNav.PAGE_NEW_PEOPLE);
        addWatchedFixed(nav, rows, "war", "War and the shadow — disputes, trials, and raiders",
                CodexNav.PAGE_WAR_SHADOW);
        addWatchedFixed(nav, rows, "sea-sky", "The deep sea and the sky",
                CodexNav.PAGE_SEA_SKY);
        addWatchedFixed(nav, rows, "invisible", "The invisible world",
                CodexNav.PAGE_INVISIBLE);
        addWatchedFixed(nav, rows, "archive", "The archive — the law tablets, the chronicle, the maps",
                CodexNav.PAGE_ARCHIVE);
        addWatchedFixed(nav, rows, "world-moving-on", "The world moving on — mainland news, passing ships, and the island aging",
                CodexNav.PAGE_WORLD_MOVING_ON);
        addWatchedFixed(nav, rows, "food-preserving", "Food preserving — smoking, caching, and the stores that last",
                CodexNav.PAGE_FOOD_PRESERVING);
        addWatchedFixed(nav, rows, "fire-keeping", "Fire keeping — banked embers, the keeper, and starting over",
                CodexNav.PAGE_FIRE_KEEPING);
        if (rows.isEmpty()) {
            return;
        }
        content.addView(CodexWidgets.sectionHeader(ctx, "Watched pages"));
        for (final WatchedPage row : rows) {
            if (row.kind == CodexNav.PAGE_PLACE) {
                final Types.Place place = Types.Place.values()[row.id];
                content.addView(nav.link(row.label, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.goPlace(place);
                    }
                }));
            } else {
                content.addView(nav.link(row.label, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(row.kind, row.id);
                    }
                }));
            }
        }
    }

    private static void addWatchedFixed(CodexNav nav, List<WatchedPage> rows,
            String key, String label, int kind) {
        if (nav.isWatched(key)) {
            rows.add(new WatchedPage(label, kind, -1));
        }
    }

    private static void addCategoriesFooter(CodexNav nav, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(CodexWidgets.sectionHeader(ctx, "Categories"));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        // Category chips open the Search tab with the term prefilled.
        String[] cats = {"Beach", "Jungle", "Stream", "Raft", "Book"};
        for (final String cat : cats) {
            row.addView(CodexWidgets.chip(ctx, cat, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.searchFor(cat);
                }
            }));
        }
        content.addView(row);
    }

    // ---------------------------------------------------------------- log rows

    /**
     * Log entries, newest first, capped — the renderHome addLogRows
     * shape: event picture, thought / dream / moral lines in journal
     * voice, person-linked lines, plain body lines, then the cap note.
     * Sleep-incoherent waking entries are skipped, as in MainActivity.
     */
    private static void addLogRows(CodexNav nav, Sim sim, LinearLayout parent,
            List<EventLog.Entry> entries, int cap) {
        // Snapshot the live list before the indexed loop (see CodexLog:
        // compactOld / load can shrink it mid-render).
        entries = new java.util.ArrayList<>(entries);
        Context ctx = nav.context();
        int shown = 0;
        for (int i = entries.size() - 1; i >= 0 && shown < cap; i--) {
            EventLog.Entry e = entries.get(i);
            if (!Aliveness.isWakingEntryVisible(sim, e)) {
                continue;
            }
            shown++;
            renderOneLogEntry(nav, sim, parent, e);
        }
        if (entries.size() > cap) {
            addSmallText(parent, "Showing the newest " + cap + " of "
                    + entries.size() + " entries.");
        }
    }

    /**
     * Render one log entry exactly as addLogRows does (event picture,
     * thought / dream / moral lines in journal voice, person-linked
     * lines, plain body lines; the illustration below its own text,
     * v1.8.10). Shared by "Latest log" / "Recently" (newest-first via
     * addLogRows) and the "Since you left" digest (ranked order).
     */
    private static void renderOneLogEntry(CodexNav nav, Sim sim, LinearLayout parent,
            EventLog.Entry e) {
        Context ctx = nav.context();
        Bitmap thumb = null;
        try {
            thumb = nav.eventImage(e);
        } catch (Exception ignored) {
            // Missing picture: the line stays text-only.
        }
        String timeChip = dayTimeChip(sim, e.minute);
        int typeColor = typeColorFor(e.category);
        final Person p = e.personId >= 0 ? sim.getPerson(e.personId) : null;
        if (EventLog.THOUGHT.equals(e.category) && p != null) {
            parent.addView(CodexWidgets.logLine(ctx, timeChip,
                    p.firstName + " thinks: \"" + e.text + "\"", typeColor,
                    personLogLink(nav, p)));
        } else if (EventLog.DREAM.equals(e.category) && p != null) {
            parent.addView(CodexWidgets.logLine(ctx, timeChip,
                    p.firstName + " dreams: \"" + e.text + "\"", typeColor,
                    personLogLink(nav, p)));
        } else if (EventLog.MORAL.equals(e.category) && p != null) {
            parent.addView(CodexWidgets.logLine(ctx, timeChip,
                    p.firstName + " — " + e.text, typeColor,
                    personLogLink(nav, p)));
        } else if (p != null) {
            // v1.8.9: same doubled-name guard as the Log page
            // (CodexLog startsWithName, v1.8.2) — entry text that
            // already starts with the person's name ("Frank caught
            // 3 fish") is shown as-is, with the name linked in
            // place, instead of "Frank — Frank caught 3 fish".
            String line = startsWithName(e.text, p.firstName)
                    ? e.text : p.firstName + " — " + e.text;
            parent.addView(CodexWidgets.logLine(ctx, timeChip,
                    line, typeColor,
                    personLogLink(nav, p)));
        } else {
            parent.addView(CodexWidgets.logLine(ctx, timeChip, e.text, typeColor));
        }
        // v1.8.10: the illustration belongs to THIS entry, so it
        // renders BELOW its own text, never above it (see
        // CodexSurvivor.addLogRows — the same misread).
        if (thumb != null) {
            ImageView image = new ImageView(ctx);
            image.setImageBitmap(thumb);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    CodexTheme.dp(ctx, CodexTheme.SPACE_32 * 4)));
            parent.addView(image);
        }
    }

    /** Same doubled-name guard as the Log page (CodexLog, v1.8.2):
     *  entry text that already starts with the person's name. */
    private static boolean startsWithName(String text, String firstName) {
        if (text == null || firstName == null) return false;
        return text.startsWith(firstName + " ")
                || text.startsWith(firstName + "'s")
                || text.equals(firstName);
    }

    private static List<CodexWidgets.LogLink> personLogLink(final CodexNav nav,
            final Person p) {
        List<CodexWidgets.LogLink> links = new ArrayList<>();
        links.add(new CodexWidgets.LogLink(p.firstName, new View.OnClickListener() {
            @Override public void onClick(View v) {
                nav.go(CodexNav.PAGE_PERSON, p.id);
            }
        }));
        return links;
    }

    private static int typeColorFor(String category) {
        if (category == null) {
            return CodexTheme.TEXT_MUTED;
        }
        if ("death".equals(category) || "health".equals(category)) {
            return CodexTheme.STAT_DANGER;
        }
        if ("food".equals(category)) {
            return CodexTheme.STAT_FOOD;
        }
        if ("water".equals(category)) {
            return CodexTheme.STAT_WATER;
        }
        if ("thought".equals(category) || "dream".equals(category)
                || "moral".equals(category)) {
            return CodexTheme.TEXT_MUTED;
        }
        return CodexTheme.statColorFor(category);
    }

    // ------------------------------------------------------------------ helpers

    private static void addFrontLineIfAny(LinearLayout card, String line) {
        if (line == null || line.trim().isEmpty()) {
            return;
        }
        card.addView(bodyText(card.getContext(), line.trim()));
    }

    /** Replicates MainActivity.customsSummary (the spec for this line). */
    private static String customsSummary(Sim sim) {
        Customs c = sim.customs;
        List<String> bits = new ArrayList<>();
        if (c.weddings > 0) {
            bits.add(c.weddings + (c.weddings == 1 ? " wedding" : " weddings"));
        }
        if (c.trials > 0) {
            bits.add(c.trials + (c.trials == 1 ? " trial" : " trials"));
        }
        if (c.exiles > 0) {
            bits.add(c.exiles + (c.exiles == 1 ? " exile" : " exiles"));
        }
        if (c.councils > 0) {
            bits.add(c.councils + (c.councils == 1 ? " council" : " councils"));
        }
        if (c.trades > 0) {
            bits.add(c.trades + " trades");
        }
        if (c.isRationing(sim)) {
            bits.add("rationing food");
        }
        Person leader = c.leader(sim);
        if (bits.isEmpty() && leader == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder("The camp's ways: ");
        sb.append(bits.isEmpty() ? "no weddings, trials or councils yet"
                : join(", ", bits));
        if (leader != null) {
            sb.append(". ").append(leader.firstName).append(" leads the council.");
        }
        sb.append(".");
        return sb.toString();
    }

    /** Replicates MainActivity.countStructures (SHELTER + LEAN_TO only). */
    private static int countStructures(Island isl, boolean sheltersOnly) {
        int n = 0;
        for (Structure s : isl.structures) {
            if (!sheltersOnly) {
                n++;
                continue;
            }
            if (s.type == Types.StructureType.SHELTER
                    || s.type == Types.StructureType.LEAN_TO) {
                n++;
            }
        }
        return n;
    }

    private static String timeOfDayWord(Sim sim) {
        int hour = sim.hourOfDay();
        if (hour < 5) {
            return "Night";
        }
        if (hour < 8) {
            return "Dawn";
        }
        if (hour < 17) {
            return "Day";
        }
        if (hour < 19) {
            return "Dusk";
        }
        return "Night";
    }

    private static String weatherWord(Sim sim) {
        if (sim.island.storm) {
            return "Storm";
        }
        if (sim.island.rainMmPerHour > 0.2) {
            return "Rain";
        }
        return "Clear";
    }

    /** Replicates WikiUi.fmtIslandTime (WikiUi is outside the compile set). */
    private static String islandDateLine(Sim sim) {
        int minuteOfDay = sim.minuteOfDay();
        int hour = minuteOfDay / 60;
        int min = minuteOfDay % 60;
        String ampm = hour >= 12 ? "PM" : "AM";
        int h12 = hour % 12;
        if (h12 == 0) {
            h12 = 12;
        }
        return "Day " + (sim.dayNumber() + 1) + " · " + h12 + ":"
                + String.format(Locale.US, "%02d", min) + " " + ampm
                + (sim.isNight() ? " (night)" : " (day)")
                + " · " + WikiUi.fmtDate(sim.currentTimeMillis());
    }

    /** Replicates WikiUi.fmtSimMinute. */
    private static String fmtSimMinute(Sim sim, long minute) {
        long day = minute / Sim.DAY_MINUTES;
        int hour = sim.hourOfMinute(minute);
        int min = sim.minuteOfMinute(minute);
        String ampm = hour >= 12 ? "PM" : "AM";
        int h12 = hour % 12;
        if (h12 == 0) {
            h12 = 12;
        }
        return "Day " + (day + 1) + ", " + h12 + ":"
                + String.format(Locale.US, "%02d", min) + " " + ampm;
    }

    /** Log-line time chip (mockup): "D14 · 6:20 PM" — day + 12-hour time
     *  with AM/PM (v1.8.9), matching the survivor Journal card. The Log
     *  tab itself uses a bare "6:40 PM" chip (the day is its group
     *  header). */
    private static String dayTimeChip(Sim sim, long minute) {
        long day = minute / Sim.DAY_MINUTES;
        int hour = sim.hourOfMinute(minute);
        int min = sim.minuteOfMinute(minute);
        return "D" + (day + 1) + " · " + WikiUi.clock12(hour, min);
    }

    /** Replicates WikiUi.fmtDateTime. */
    private static String fmtDateTime(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("EEE, MMM d, yyyy · h:mm a",
                Locale.getDefault());
        return f.format(new Date(epochMs));
    }

    /** Replicates WikiUi.pretty (enum name to display words). */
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

    private static String join(String sep, List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private static void addLinkSpan(SpannableString ss, int start, int end,
            final View.OnClickListener onClick) {
        ss.setSpan(new ClickableSpan() {
            @Override public void onClick(View widget) {
                onClick.onClick(widget);
            }

            @Override public void updateDrawState(TextPaint ds) {
                ds.setColor(CodexTheme.ACCENT_EMBER);
                ds.setUnderlineText(true);
                ds.setFakeBoldText(true);
            }
        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ------------------------------------------------------- text view helpers
    // CodexWidgets has no plain body/small/title builders; these use
    // CodexTheme tokens only (face, size, colour, line height).

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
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
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static void addBodyText(LinearLayout parent, String text) {
        parent.addView(bodyText(parent.getContext(), text));
    }

    private static void addSmallText(LinearLayout parent, String text) {
        parent.addView(smallText(parent.getContext(), text));
    }

    private static void addTitle(LinearLayout content, String text) {
        Context ctx = content.getContext();
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.title(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(tv);
    }

    // ------------------------------------------------------------ small types

    private static final class Attention {
        final Person person;
        final int score;
        final int health;
        final List<String> reasons;

        Attention(Person person, int score, int health, List<String> reasons) {
            this.person = person;
            this.score = score;
            this.health = health;
            this.reasons = reasons;
        }
    }

    private static final class WatchedPage {
        final String label;
        final int kind;
        final int id;

        WatchedPage(String label, int kind, int id) {
            this.label = label;
            this.kind = kind;
            this.id = id;
        }
    }

    /** One "Since you left" candidate: entry + severity tier + whether
     *  it is a serious health problem (breaks ties within a tier). */
    private static final class DigestEntry {
        final EventLog.Entry entry;
        final int tier;
        final boolean serious;

        DigestEntry(EventLog.Entry entry, int tier) {
            this.entry = entry;
            this.tier = tier;
            this.serious = tier == 3 && seriousHealthEntry(entry.text);
        }
    }
}

package com.castaway.sim;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Climate;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Faction;
import com.castaway.sim.engine.FoodItem;
import com.castaway.sim.engine.Forest;
import com.castaway.sim.engine.Island;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Tool;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.Units;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Codex tab (CODEX-DESIGN.md 5.5): the wiki of items, places, species
 * and system pages.
 *
 * <p>Categories as cards: Items, Places, Plants, Animals, Weather,
 * Stats, Replay, plus the system pages (Leaving the island, What they
 * know, The island's past, The far island, Great works, Play, Mind's
 * depths, Sky and deep time, Other people arriving, Ecology as a web,
 * Food stores, The camp) and the factions list (inventory C-5:
 * factions have no other Codex list home). Undiscovered places appear
 * as silhouettes with {@code ???} until a survivor finds them (places
 * use {@code sim.island.isDiscovered}).
 *
 * <p>Plants, Animals and Weather are real list pages now (v1.8.11),
 * rendered from engine data only — see {@link #renderPlants},
 * {@link #renderAnimals} and {@link #renderWeather}. The shell chunk
 * owns their page kinds: until it adds them to {@code CodexNav}, the
 * category cards call {@code nav.go} with the provisional literals
 * 108 (Plants), 109 (Animals) and 110 (Weather), and the shell must
 * wire those kinds to the three render methods in
 * {@code MainActivity.renderCurrent}. Stats (104) and Replay (103)
 * are the same arrangement: literals here, constants + wiring owned
 * by the shell chunk; the Stats and Replay screens themselves are
 * other chunks' work.
 *
 * <p>No per-species or per-animal entry page exists, so tree-species
 * rows are plain text (not a dead link) and animal rows link to the
 * Ecology page while its flag is on and to the Camp page otherwise —
 * the two pages where wildlife already lives. Plant food kinds in
 * the stores (fruit, herbs) link to the Food page, where each kind
 * already has its own card. The engine keeps no discovered flag for
 * species or wildlife, so a {@code ???} row on those two pages means
 * only "no living record in the engine" — a species with no living
 * tree, or a kind with no animal left — never "never seen": the
 * engine cannot tell those apart, and nothing here invents the
 * distinction.
 *
 * <p>Items has no single page either: its card opens the Camp (tools
 * list + food link) and the Items section below lists every tool and
 * the food stores directly. Places has no list page either: its card
 * opens the Island home map and the Places section below lists every
 * place.
 *
 * <p>Items have no undiscovered state to show: tools and food kinds
 * have no discovered flag in the engine (inventory B-2) — a tool or
 * food kind only exists in these lists once it is already in the camp
 * stores, so every listed item is known. Only places silhouette.
 *
 * <p>Presentation only from {@link CodexWidgets} + {@link CodexTheme}:
 * no raw hex, font name or spacing value lives here. Read-only Sim
 * access, no RNG consumed, no state mutated. Plain Java + framework
 * Views only, minSdk 26.
 */
public final class CodexCodex {

    private CodexCodex() {}

    /**
     * Renders the Codex tab into {@code content}: category cards (Items,
     * Places, Plants, Animals, Weather, Stats, Replay), then the Items,
     * Places and Factions entry lists, then the system-page cards, then
     * the World and More sections (v1.8.9: the old dock overflow's home).
     * Gated system pages (Beyond, Works, Play, Mind, Sky, Arrivals,
     * Ecology) are omitted while their engine flag is off, matching the
     * home page's gating.
     */
    public static void render(CodexNav nav, Sim sim, LinearLayout content,
            CodexWorld.WorldControls worldControls) {
        Context ctx = nav.context();

        content.addView(titleText(ctx, "Codex"));
        content.addView(smallText(ctx, "What the camp has found, made, and learned — "
                + "every item, place, and group, kept in one book."));

        // ---------------------------------------------------------- categories
        content.addView(CodexWidgets.sectionHeader(ctx, "Categories"));
        addCategoryCard(nav, ctx, content, "Items",
                toolCountText(sim) + " · " + (int) sim.island.totalMeals(sim.elapsedMinutes)
                        + " meals in store",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_CAMP, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "Places",
                discoveredCount(sim) + " of " + Types.Place.values().length + " found",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.goHome();
                    }
                });
        addCategoryCard(nav, ctx, content, "Plants",
                "Trees, fruit, and herbs",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // PAGE_PLANTS = 108 (provisional literal — the
                        // shell chunk owns the CodexNav constant and
                        // wires it to renderPlants below).
                        nav.go(108, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "Animals",
                "Birds, crabs, fish, pigs, snakes, insects",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // PAGE_ANIMALS = 109 (provisional literal — the
                        // shell chunk owns the CodexNav constant and
                        // wires it to renderAnimals below).
                        nav.go(109, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "Weather",
                "Rain, wind, and the sky today",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // PAGE_WEATHER = 110 (provisional literal — the
                        // shell chunk owns the CodexNav constant and
                        // wires it to renderWeather below).
                        nav.go(110, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "Stats",
                "Population, health, food, water, morale",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // PAGE_STATS = 104: new page kind, owned by the
                        // shell chunk — no CodexNav.PAGE_STATS constant
                        // exists yet (the Stats screen is chunk J2's).
                        nav.go(104, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "Replay",
                "Daily recaps and the timeline",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // PAGE_REPLAY = 103: new page kind, owned by the
                        // shell chunk — no CodexNav.PAGE_REPLAY constant
                        // exists yet (the Replay screen is chunk J1's).
                        nav.go(103, 0);
                    }
                });

        // --------------------------------------------------------------- items
        content.addView(CodexWidgets.sectionHeader(ctx, "Items"));
        if (sim.island.tools.isEmpty()
                && sim.island.totalMeals(sim.elapsedMinutes) <= 0) {
            content.addView(bodyText(ctx, "Nothing in the stores yet — no tools, no food."));
        }
        for (int i = 0; i < sim.island.tools.size(); i++) {
            final int toolIndex = i;
            final Tool tool = sim.island.tools.get(i);
            String owner = "Shared";
            if (tool.ownerId >= 0) {
                Person ownerPerson = sim.getPerson(tool.ownerId);
                if (ownerPerson != null) {
                    owner = ownerPerson.firstName;
                }
            }
            addEntryRow(nav, ctx, content, pretty(tool.type.name()),
                    "Condition " + (int) tool.condition + "% · " + owner,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_TOOL, toolIndex);
                        }
                    });
        }
        addEntryRow(nav, ctx, content, "Food stores",
                (int) sim.island.totalMeals(sim.elapsedMinutes) + " meals in store · "
                        + Units.gallons(sim.island.storedWaterLitres(sim.elapsedMinutes))
                        + " of water",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_FOOD, 0);
                    }
                });

        // -------------------------------------------------------------- places
        content.addView(CodexWidgets.sectionHeader(ctx, "Places"));
        for (final Types.Place place : Types.Place.values()) {
            if (!sim.island.isDiscovered(place)) {
                // Silhouette (doc 5.5): no name, no data, not tappable.
                LinearLayout card = CodexWidgets.entryCard(ctx);
                card.addView(headingText(ctx, "???"));
                card.addView(smallText(ctx, "Not found yet."));
                content.addView(card);
                continue;
            }
            int hereCount = 0;
            for (Person p : sim.alivePeople()) {
                if (p.location == place) {
                    hereCount++;
                }
            }
            final String here = hereCount == 0 ? "No one is here right now."
                    : hereCount + " here now";
            addEntryRow(nav, ctx, content, pretty(place.name()), here,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.goPlace(place);
                        }
                    });
        }

        // ------------------------------------------------------------ factions
        content.addView(CodexWidgets.sectionHeader(ctx, "Factions"));
        if (sim.factions.isEmpty()) {
            content.addView(bodyText(ctx, "No groups have formed yet."));
        }
        for (final Faction faction : sim.factions) {
            String status = faction.active ? "Active"
                    : (faction.mergedIntoId >= 0 ? "Merged" : "Fallen apart");
            addEntryRow(nav, ctx, content, faction.name,
                    faction.memberIds.size() + " members · " + status,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_FACTION, faction.id);
                        }
                    });
        }

        // v1.8.11 (chunk K): the Relationships page's only Codex-tab
        // entry point — the web of bonds between the living.
        // PAGE_RELATIONSHIPS = 106, centre person 0 = whole web.
        addEntryRow(nav, ctx, content, "Relationships",
                sim.aliveCount() + " alive",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_RELATIONSHIPS, 0);
                    }
                });

        // --------------------------------------------------------- system pages
        content.addView(CodexWidgets.sectionHeader(ctx, "The island's systems"));
        addCategoryCard(nav, ctx, content, "Leaving the island",
                "Raft, signal fire, SOS, sightings",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_ESCAPE, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "What they know",
                "Crafts, knowers, books",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_KNOWLEDGE, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "The island's past",
                "Ruins, carvings, old bones, the wreck",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_PAST, 0);
                    }
                });
        if (Sim.V17_G7_BEYOND_ISLAND) {
            addCategoryCard(nav, ctx, content, "The far island",
                    "Canoe, trips, strangers",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_BEYOND, 0);
                        }
                    });
        }
        if (Sim.V18_G7_GREAT_WORKS) {
            addCategoryCard(nav, ctx, content, "Great works",
                    "Projects, the chronicle, time capsules",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_WORKS, 0);
                        }
                    });
        }
        if (Sim.V18_G6_PLAY) {
            addCategoryCard(nav, ctx, content, "Play",
                    "Games, contests, pranks",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_PLAY, 0);
                        }
                    });
        }
        if (Sim.V18_G5_MIND_DEPTHS) {
            addCategoryCard(nav, ctx, content, "Mind's depths",
                    "What the island does to the mind",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_MIND, 0);
                        }
                    });
        }
        if (Sim.V18_G2_SKY_TIME) {
            addCategoryCard(nav, ctx, content, "Sky and deep time",
                    "Eclipses, comets, deep time",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_SKY, 0);
                        }
                    });
        }
        if (Sim.V18_G3_ARRIVALS) {
            addCategoryCard(nav, ctx, content, "Other people arriving",
                    "Newcomers, visitors, rescue",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_ARRIVALS, 0);
                        }
                    });
        }
        if (Sim.V18_G4_ECOLOGY) {
            addCategoryCard(nav, ctx, content, "Ecology as a web",
                    "Rats, reef, turtles, the food web",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_ECOLOGY, 0);
                        }
                    });
        }
        if (Sim.V18_G1_CIVILIZATION) {
            addCategoryCard(nav, ctx, content, "Civilization",
                    "Laws, shells, market day, the school",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_CIVILIZATION, 0);
                        }
                    });
        }
        if (Sim.V19_G1_SACRED) {
            addCategoryCard(nav, ctx, content, "Sacred objects",
                    "Things the camp keeps as sacred",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_SACRED, 0);
                        }
                    });
        }
        if (Sim.V19_G2_NEW_PEOPLE) {
            addCategoryCard(nav, ctx, content, "The new people",
                    "The last founder, the colony's name, coming of age",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_NEW_PEOPLE, 0);
                        }
                    });
        }
        if (Sim.V19_G3_WAR_SHADOW) {
            addCategoryCard(nav, ctx, content, "War and the shadow",
                    "Disputes, trials, and raiders",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_WAR_SHADOW, 0);
                        }
                    });
        }
        if (Sim.V19_G6_ARCHIVE) {
            addCategoryCard(nav, ctx, content, "The archive",
                    "The law tablets, the chronicle, the maps",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_ARCHIVE, 0);
                        }
                    });
        }
        if (Sim.V19_G7_WORLD_ON) {
            addCategoryCard(nav, ctx, content, "The world moving on",
                    "Mainland news, passing ships, the island aging",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_WORLD_MOVING_ON, 0);
                        }
                    });
        }
        if (Sim.VLONG_L1_PRESERVE) {
            addCategoryCard(nav, ctx, content, "Food preserving",
                    "Smoking, caching, and stores that last",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_FOOD_PRESERVING, 0);
                        }
                    });
        }
        if (Sim.VLONG_L2_FIREKEEP) {
            addCategoryCard(nav, ctx, content, "Fire keeping",
                    "Banked embers, the keeper, starting over",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_FIRE_KEEPING, 0);
                        }
                    });
        }
        if (Sim.VLONG_L3_TREATMENT) {
            addCategoryCard(nav, ctx, content, "Treatment",
                    "Care for the sick and injured, and the healing lore",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_TREATMENT, 0);
                        }
                    });
        }
        if (Sim.VLONG_L4_PAIRS) {
            addCategoryCard(nav, ctx, content, "Households",
                    "Pairing off, lasting households, children",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_PAIRS, 0);
                        }
                    });
        }
        addCategoryCard(nav, ctx, content, "Food stores",
                (int) sim.island.totalMeals(sim.elapsedMinutes) + " meals in store",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_FOOD, 0);
                    }
                });
        addCategoryCard(nav, ctx, content, "The camp",
                sim.island.structures.size() + " structures · "
                        + sim.island.tools.size() + " tools",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_CAMP, 0);
                    }
                });

        // --------------------------------------------------------- world + more
        // v1.8.9: the old dock overflow's actions (seed, reset, save,
        // load, Link/Sync/Refresh/About) live here now — the dock is
        // gone, and the speeds with it.
        if (worldControls != null) {
            CodexWorld.addWorldSection(nav, worldControls, content);
        }
    }

    // ------------------------------------------------------- category pages
    // v1.8.11: real list pages for Plants, Animals and Weather. Each is
    // rendered from engine data only (see the per-method notes); the
    // shell chunk wires the provisional page kinds 108/109/110 to them
    // in MainActivity.renderCurrent. Read-only Sim access, no RNG, no
    // state mutated — same rules as render() above.

    /** Newest-first cap for the weather log, matching the survivor
     *  "Their log" cap of 50. */
    private static final int WEATHER_LOG_CAP = 50;

    /**
     * Plants list page. Two sections, both from the engine:
     *
     * <ul>
     * <li>"Trees" — one row per {@code Forest.Species} (COCONUT,
     * BREADFRUIT, MANGO), aggregated from {@code sim.forest.trees}:
     * living trees of that species and the ripe fruit hanging on them.
     * The name is the engine's own plain name for the species
     * ({@code Tree.name()}: "coconut palm", "breadfruit tree",
     * "mango tree"). No per-species entry page exists, so the rows are
     * plain text, not links. A species with no living tree renders as
     * a {@code ???} silhouette (see the class note: no discovered flag
     * exists for species, so this means "no living tree recorded").</li>
     * <li>"In the stores" — the plant food kinds actually in the camp
     * stores ({@code Types.FoodKind.FRUIT} and {@code HERBS}),
     * aggregated over unspoiled {@code sim.island.foodStores} items
     * exactly as the Food page aggregates them. Each row links to the
     * Food page, where that kind already has its own card. Kinds not
     * in the stores are simply absent (the file's standing rule for
     * food kinds); when neither kind is stored, the Items section's
     * empty-state line is reused verbatim.</li>
     * </ul>
     *
     * <p>Not built, for lack of engine data: herb species (no herb
     * plant is recorded anywhere — HERBS exists only as a stored food
     * kind), edibility (no edibility field exists for any plant), and
     * per-species season / regrowth (no per-species season is recorded;
     * fruiting is a forest-wide seasonal multiplier).
     */
    public static void renderPlants(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(titleText(ctx, "Plants"));

        content.addView(CodexWidgets.sectionHeader(ctx, "Trees"));
        for (Forest.Species species : Forest.Species.values()) {
            int trees = 0;
            double fruit = 0;
            String displayName = null;
            for (Forest.Tree t : sim.forest.trees) {
                if (t.species != species || !t.alive) {
                    continue;
                }
                trees++;
                fruit += t.fruit;
                if (displayName == null) {
                    displayName = pretty(t.name());
                }
            }
            if (trees == 0) {
                addSilhouetteRow(ctx, content);
                continue;
            }
            int fruitMeals = (int) fruit;
            addPlainRow(ctx, content, displayName,
                    trees + (trees == 1 ? " tree · " : " trees · ")
                            + fruitMeals
                            + (fruitMeals == 1 ? " meal of ripe fruit"
                                    : " meals of ripe fruit"));
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "In the stores"));
        boolean anyStored = false;
        for (Types.FoodKind kind : new Types.FoodKind[]{
                Types.FoodKind.FRUIT, Types.FoodKind.HERBS}) {
            double meals = 0;
            double litres = 0;
            for (FoodItem food : sim.island.foodStores) {
                if (food.kind != kind || food.isSpoiled(sim.elapsedMinutes)) {
                    continue;
                }
                meals += food.meals;
                litres += food.litres;
            }
            if (meals <= 0 && litres <= 0) {
                continue;
            }
            anyStored = true;
            final String stock = meals > 0
                    ? (int) meals + " meals in store"
                    : Units.gallons(litres) + " in store";
            addEntryRow(nav, ctx, content, pretty(kind.name()), stock,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_FOOD, 0);
                        }
                    });
        }
        if (!anyStored) {
            content.addView(bodyText(ctx, "Nothing in the stores yet — no tools, no food."));
        }
    }

    /**
     * Animals list page. One row per {@code Types.Wildlife} kind
     * (BIRDS, CRABS, FISH, PIGS, SNAKES, INSECTS), counted from
     * {@code sim.island.wildlife(kind)} — the same source the Camp page
     * reads: the structured totals mirrored by
     * {@code WildlifePopulations} for five kinds, and the
     * {@code Insects}-maintained total for insects. Rows link to the
     * Ecology page while its flag is on and to the Camp page otherwise
     * (the two pages where wildlife already lives); there is no
     * per-animal entry page. A kind with no animal left renders as a
     * {@code ???} silhouette (see the class note: no discovered flag
     * exists for wildlife, so this means "none left recorded").
     *
     * <p>Not built, for lack of engine data: the Ecology extras (rats,
     * invasives, predators, reef, turtles, whale) are event counts on
     * the Ecology page, not animal kinds, so they do not appear as
     * rows here; and no threat / edibility / tameness field exists for
     * any wildlife kind.
     */
    public static void renderAnimals(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(titleText(ctx, "Animals"));

        final boolean ecologyOn = Sim.V18_G4_ECOLOGY;
        for (Types.Wildlife w : Types.Wildlife.values()) {
            double count = sim.island.wildlife(w);
            if (count < 1) {
                addSilhouetteRow(ctx, content);
                continue;
            }
            addEntryRow(nav, ctx, content, pretty(w.name()),
                    (int) count + " on the island",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (ecologyOn) {
                                nav.go(CodexNav.PAGE_ECOLOGY, 0);
                            } else {
                                nav.go(CodexNav.PAGE_CAMP, 0);
                            }
                        }
                    });
        }
    }

    /**
     * Weather list page. Current conditions first, in the Island
     * home's own line ({@code Units.temp} in °F, humidity, wind,
     * raining/dry, STORM — the exact composition of
     * {@code CodexIsland}'s weather section), then the current regime
     * ({@code sim.weather.regimeName()}) and the climate year
     * ({@code Climate.summary(sim)}) — both verbatim engine strings.
     * Then "In the log": the {@code EventLog.WEATHER} entries,
     * newest first, grouped under "Day N" headers exactly as the Log
     * tab groups entries, with 12-hour time chips
     * ({@code WikiUi.clock12} via {@code Sim.hourOfMinute} /
     * {@code minuteOfMinute}) and the weather type-dot colour
     * ({@code CodexTheme.STAT_WATER}, as in {@code CodexLog}). The
     * log section is omitted when no weather entry is recorded — the
     * current-conditions lines above still show the weather. There is
     * no per-weather-kind entry page, so log rows link nowhere; the
     * Log tab is where linked entries live.
     *
     * <p>Not built, for lack of engine data: no weather-kind enum
     * exists (no Clear/Rain/Storm/Fog state — fog does not exist as a
     * state), so there is no list of weather kinds to enumerate; and
     * no forecast is recorded anywhere.
     */
    public static void renderWeather(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        content.addView(titleText(ctx, "Weather"));

        Island isl = sim.island;
        String weather = Units.temp(isl.tempC) + " · humidity " + (int) isl.humidity + "%"
                + " · wind " + Units.wind(isl.windKmh)
                + (isl.rainMmPerHour > 0.2
                        ? " · raining " + Units.rainPerHour(isl.rainMmPerHour) : " · dry")
                + (isl.storm ? " · STORM" : "");
        content.addView(bodyText(ctx, weather));
        content.addView(bodyText(ctx, sim.weather.regimeName()));
        content.addView(bodyText(ctx, Climate.summary(sim)));

        List<EventLog.Entry> entries = new ArrayList<>(sim.log.entries());
        int total = 0;
        for (EventLog.Entry e : entries) {
            if (EventLog.WEATHER.equals(e.category)) {
                total++;
            }
        }
        if (total == 0) {
            return;
        }
        content.addView(CodexWidgets.sectionHeader(ctx, "In the log"));
        int shown = 0;
        int currentDay = -1;
        for (int i = entries.size() - 1; i >= 0 && shown < WEATHER_LOG_CAP; i--) {
            EventLog.Entry e = entries.get(i);
            if (!EventLog.WEATHER.equals(e.category)) {
                continue;
            }
            int day = (int) (e.minute / Sim.DAY_MINUTES);
            if (day != currentDay) {
                currentDay = day;
                content.addView(CodexWidgets.sectionHeader(ctx, "Day " + (day + 1)));
            }
            content.addView(CodexWidgets.logLine(ctx,
                    WikiUi.clock12(sim.hourOfMinute(e.minute), sim.minuteOfMinute(e.minute)),
                    e.text == null ? "" : e.text, CodexTheme.STAT_WATER));
            shown++;
        }
        if (total > WEATHER_LOG_CAP) {
            content.addView(smallText(ctx,
                    "Showing the newest " + WEATHER_LOG_CAP + " of " + total + " entries."));
        }
    }

    // ------------------------------------------------------------ private help

    private static String toolCountText(Sim sim) {
        int n = sim.island.tools.size();
        return n + (n == 1 ? " tool" : " tools");
    }

    private static int discoveredCount(Sim sim) {
        int n = 0;
        for (Types.Place place : Types.Place.values()) {
            if (sim.island.isDiscovered(place)) {
                n++;
            }
        }
        return n;
    }

    /** "FISHING_LINE" -&gt; "Fishing line"; "fishing" -&gt; "Fishing". */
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

    private static TextView titleText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.title(ctx));
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static TextView headingText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.heading(ctx));
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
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
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TOOLTIP);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    /** One category card: heading + subline, tappable, 44dp touch target. */
    private static void addCategoryCard(CodexNav nav, Context ctx, LinearLayout content,
            String title, String sub, View.OnClickListener onClick) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(headingText(ctx, title));
        card.addView(smallText(ctx, sub));
        card.setClickable(true);
        card.setFocusable(true);
        card.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        if (onClick != null) {
            card.setOnClickListener(onClick);
        }
        content.addView(card);
    }

    /** One entry row: name + subline, tappable, 44dp touch target. */
    private static void addEntryRow(CodexNav nav, Context ctx, LinearLayout content,
            String title, String sub, View.OnClickListener onClick) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(headingText(ctx, title));
        card.addView(smallText(ctx, sub));
        card.setClickable(true);
        card.setFocusable(true);
        card.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        if (onClick != null) {
            card.setOnClickListener(onClick);
        }
        content.addView(card);
    }

    /** One entry row with no page to open: plain text, not a dead link. */
    private static void addPlainRow(Context ctx, LinearLayout content,
            String title, String sub) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(headingText(ctx, title));
        card.addView(smallText(ctx, sub));
        content.addView(card);
    }

    /** "???" silhouette row, exactly as the Places list renders an
     * undiscovered place: no name, no data, not tappable. */
    private static void addSilhouetteRow(Context ctx, LinearLayout content) {
        LinearLayout card = CodexWidgets.entryCard(ctx);
        card.addView(headingText(ctx, "???"));
        card.addView(smallText(ctx, "Not found yet."));
        content.addView(card);
    }
}

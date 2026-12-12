package com.castaway.sim;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Aliveness;
import com.castaway.sim.engine.Arrivals;
import com.castaway.sim.engine.BeyondIsland;
import com.castaway.sim.engine.Civilization;
import com.castaway.sim.engine.SacredObjects;
import com.castaway.sim.engine.WarShadow;
import com.castaway.sim.engine.Archive;
import com.castaway.sim.engine.Ecology;
import com.castaway.sim.engine.Escape;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.GreatWorks;
import com.castaway.sim.engine.InvisibleWorld;
import com.castaway.sim.engine.IslandPast;
import com.castaway.sim.engine.Knowledge;
import com.castaway.sim.engine.MindDepths;
import com.castaway.sim.engine.NewPeople;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Play;
import com.castaway.sim.engine.SeaSky;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.SkyTime;
import com.castaway.sim.engine.Structure;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.WorldMovingOn;
import com.castaway.sim.engine.FireKeeping;
import com.castaway.sim.engine.FoodPreserving;
import com.castaway.sim.engine.Treatment;
import com.castaway.sim.engine.PairFormation;
import com.castaway.sim.engine.Units;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Castaway Codex group / system pages (CODEX-DESIGN.md 5.5, 8.5, 9.1, 9.2).
 *
 * <p>Eleven public static renderers, one per system page: Escape, Knowledge,
 * IslandPast, BeyondIsland, GreatWorks, Play, MindDepths, SkyTime,
 * Arrivals, Ecology and Civilization. Each renderer follows the generic entity template
 * (9.1): header with serif title and key number in display mono,
 * fact chips, infobox where the old page had labelled facts, sections in
 * the old page's order, timeline / log lines where the old page showed
 * them, then the tier-3 "All data" safety net (8.5) on the backing group
 * object, so nothing is lost even where the nicer sections do not cover
 * a field.
 *
 * <p>The old renderers in MainActivity (renderEscape, renderKnowledge,
 * renderIslandPast, renderBeyond, renderGreatWorks, renderPlay,
 * renderMindDepths, renderSkyTime, renderArrivals, renderEcology) are
 * the spec for WHAT each page shows; this file only restyles HOW it
 * looks. Their labels, sentences and empty states are carried over
 * verbatim — including every Mind's depths line, which the v1.8.3 tone
 * audit already found plain and respectful.
 *
 * <p>Presentation comes only from {@link CodexWidgets} and
 * {@link CodexTheme}: no raw hex, font name or spacing value lives in
 * this file. Sim engine untouched: read-only Sim access, no RNG
 * consumed, no state mutated. Plain Java + framework Views only,
 * minSdk 26.
 *
 * <p>Ecology note: the G4 Ecology renderer is written against
 * renderEcology as spec and is ready to wire when its flag flips; the
 * sim object it reads ({@code sim.ecology}) already exists.
 */
public final class CodexPagesB {

    private CodexPagesB() {}

    // ------------------------------------------------------------ text helpers
    // CodexWidgets has no title / body builders, so these three small
    // builders style plain TextViews from CodexTheme tokens only.

    private static Context ctx(CodexNav nav) {
        return nav.context();
    }

    private static TextView titleView(Context context, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.title(context));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        return tv;
    }

    private static TextView bodyView(Context context, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(context));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        return tv;
    }

    private static TextView smallView(Context context, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(context));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TOOLTIP);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        return tv;
    }

    private static void addBody(LinearLayout parent, Context context, String text) {
        parent.addView(bodyView(context, text));
    }

    private static void addSmall(LinearLayout parent, Context context, String text) {
        parent.addView(smallView(context, text));
    }

    private static void addSection(LinearLayout content, Context context, String label) {
        content.addView(CodexWidgets.sectionHeader(context, label));
    }

    /** One entry card holding body lines. */
    private static LinearLayout cardWithLines(Context context, List<String> lines) {
        LinearLayout card = CodexWidgets.entryCard(context);
        for (String line : lines) {
            addBody(card, context, line);
        }
        return card;
    }

    /** Horizontal row of fact chips (doc 9.1: up to 4, under the key number).
     *  A wrapping row, not a plain horizontal LinearLayout: overflowing
     *  chips used to measure AT_MOST and ellipsize ("0 capsu…", "2…").
     *  The row is MATCH_PARENT wide so the wrap has an exact limit. */
    private static void addChips(Context context, LinearLayout content, String... chips) {
        CodexWidgets.ChipFlowRow row = new CodexWidgets.ChipFlowRow(context,
                CodexTheme.dp(context, CodexTheme.SPACE_8));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        for (String chipText : chips) {
            if (chipText == null || chipText.isEmpty()) {
                continue;
            }
            row.addView(CodexWidgets.chip(context, chipText));
        }
        content.addView(row);
    }

    /**
     * Page header (doc 9.1 / 9.2): Serif title, day stamp, key number
     * in display mono with its label, fact chips, and the old Talk / Edit /
     * History / Watch actions as chips (Watch toggles follow state, Edit
     * opens the note editor, History opens the log).
     */
    private static void addHeader(CodexNav nav, LinearLayout content, Sim sim,
            String title, final String watchKey, String keyLabel,
            String keyValue, int keyColor, String... chips) {
        Context context = ctx(nav);
        content.addView(titleView(context, title));
        content.addView(CodexWidgets.dayStamp(context, sim.dayNumber() + 1));
        content.addView(CodexWidgets.keyNumber(context, keyValue, keyColor));
        addSmall(content, context, keyLabel);
        addChips(context, content, chips);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        final boolean watched = nav.isWatched(watchKey);
        TextView watch = CodexWidgets.chip(context, watched ? "Unwatch" : "Watch",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.setWatched(watchKey, !nav.isWatched(watchKey));
                        nav.refresh();
                    }
                });
        TextView edit = CodexWidgets.chip(context, "Edit note",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.openNoteEditor(watchKey, title);
                    }
                });
        TextView history = CodexWidgets.chip(context, "History",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_LOG, 0);
                    }
                });
        for (TextView chip : new TextView[]{watch, edit, history}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = CodexTheme.dp(context, CodexTheme.SPACE_8);
            lp.bottomMargin = CodexTheme.dp(context, CodexTheme.SPACE_8);
            chip.setLayoutParams(lp);
            actions.addView(chip);
        }
        content.addView(actions);
    }

    private static void addInfobox(LinearLayout content, Context context,
            List<CodexWidgets.InfoRow> rows) {
        content.addView(CodexWidgets.infobox(context, rows));
    }

    private static CodexWidgets.InfoRow row(String label, String value) {
        return new CodexWidgets.InfoRow(label, value);
    }

    /** One person row: linked name + a plain suffix, as the old pages show. */
    private static void addPersonRow(CodexNav nav, LinearLayout content,
            Person p, String suffix) {
        if (p == null) {
            return;
        }
        Context context = ctx(nav);
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.addView(nav.personLink(p));
        if (suffix != null && !suffix.isEmpty()) {
            TextView rest = bodyView(context, suffix);
            rest.setTextColor(CodexTheme.TEXT_SECONDARY);
            line.addView(rest);
        }
        content.addView(line);
    }

    /** Categories footer terms from the old page, as chips that open
     *  the Search tab with the term prefilled. */
    private static void addCategoriesLine(final CodexNav nav, LinearLayout content,
            Context context, String... categories) {
        if (!CodexEntity.showRaw) return;
        content.addView(CodexWidgets.sectionHeader(context, "Categories"));
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        for (final String cat : categories) {
            row.addView(CodexWidgets.chip(context, cat, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.searchFor(cat);
                }
            }));
        }
        content.addView(row);
    }

    // ------------------------------------------------------------ small formats

    private static int dayOf(long minute) {
        return (int) (minute / Sim.DAY_MINUTES) + 1;
    }

    private static String signed(double v) {
        return (v >= 0 ? "+" : "") + (int) Math.round(v);
    }

    /** "Day 4, 2:30 PM" for a sim minute, from the sim's own clock helpers. */
    private static String fmtSimMinute(Sim sim, long minute) {
        int hour = sim.hourOfMinute(minute);
        int min = sim.minuteOfMinute(minute);
        String ampm = hour >= 12 ? "PM" : "AM";
        int h12 = hour % 12;
        if (h12 == 0) {
            h12 = 12;
        }
        return "Day " + dayOf(minute) + ", " + h12 + ":"
                + (min < 10 ? "0" : "") + min + " " + ampm;
    }

    private static int logColor(String category) {
        if (category == null) {
            return CodexTheme.TEXT_MUTED;
        }
        if ("death".equals(category)) {
            return CodexTheme.STAT_DANGER;
        }
        if ("discovery".equals(category)) {
            return CodexTheme.STAT_HEALTH;
        }
        if ("weather".equals(category)) {
            return CodexTheme.STAT_WATER;
        }
        if ("food".equals(category)) {
            return CodexTheme.STAT_FOOD;
        }
        if ("danger".equals(category) || "health".equals(category)) {
            return CodexTheme.STAT_DANGER;
        }
        return CodexTheme.TEXT_MUTED;
    }

    /**
     * Log lines, newest first, capped — the old addLogRows shape, in Codex
     * log-line form (time chip + journal text + type dot, linked names).
     * Applies the same sleep-coherence guard the old renderer applied.
     */
    private static void addLogLines(CodexNav nav, Sim sim, LinearLayout content,
            List<EventLog.Entry> entries, int cap) {
        Context context = ctx(nav);
        int shown = 0;
        for (int i = entries.size() - 1; i >= 0 && shown < cap; i--) {
            EventLog.Entry e = entries.get(i);
            if (!Aliveness.isWakingEntryVisible(sim, e)) {
                continue;
            }
            shown++;
            List<CodexWidgets.LogLink> links = null;
            if (e.personId >= 0) {
                final Person p = sim.getPerson(e.personId);
                if (p != null) {
                    links = new ArrayList<>();
                    links.add(new CodexWidgets.LogLink(p.firstName,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    nav.go(CodexNav.PAGE_PERSON, p.id);
                                }
                            }));
                }
            }
            content.addView(CodexWidgets.logLine(context,
                    fmtSimMinute(sim, e.minute), e.text, logColor(e.category), links));
        }
        if (entries.size() > cap) {
            addSmall(content, context,
                    "Showing the newest " + cap + " of " + entries.size() + " entries.");
        }
    }

    // ------------------------------------------------------------------- Escape
    // Inventory rows 209-214. Spec: MainActivity.renderEscape (3571-3667).
    // Key number: the engine DOES compute a rescue-adjacent chance —
    // Escape.noticeChance(sim), the chance a passing ship is noticed
    // (0-95%, watcher + signal fire + SOS raise it, storm/rain lower it).
    // There is no separate "rescue chance" field, so the key number is
    // that notice chance, labelled exactly as such; raft build % (stage
    // and seaworthiness) rides in the chips and the raft card.

    public static void renderEscape(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Escape e = sim.escape;
        int noticePct = (int) Math.round(Escape.noticeChance(sim) * 100);
        String raftChip;
        if (!e.voyageCrew.isEmpty()) {
            raftChip = "At sea";
        } else if (e.raftStage >= Escape.RAFT_STAGES) {
            raftChip = "Raft ready · " + (int) e.raftSeaworthiness + "% seaworthy";
        } else if (e.raftStage > 0) {
            raftChip = "Raft stage " + e.raftStage + " of " + Escape.RAFT_STAGES;
        } else {
            raftChip = "No raft yet";
        }
        addHeader(nav, content, sim, "Leaving the island", "escape",
                "Chance a passing ship is noticed", noticePct + "%",
                CodexTheme.STAT_WATER,
                raftChip,
                e.signalBuilt ? "Signal fire built" : "No signal fire",
                e.shipsSeen + " ship" + (e.shipsSeen == 1 ? "" : "s") + " seen");
        addBody(content, context,
                "Nobody has ever been rescued from this island. A raft can still "
                        + "be built, a signal fire kept, SOS spelled in the sand — "
                        + "and a ship on the horizon can still be missed.");

        addSection(content, context, "The raft");
        List<String> raftLines = new ArrayList<>();
        if (!e.voyageCrew.isEmpty()) {
            StringBuilder crew = new StringBuilder();
            for (int id : e.voyageCrew) {
                Person p = sim.getPerson(id);
                if (crew.length() > 0) {
                    crew.append(", ");
                }
                crew.append(p == null ? "someone" : p.firstName);
            }
            raftLines.add("Out at sea with " + crew + " aboard — "
                    + (int) e.voyageSeaworthiness + "% seaworthy, "
                    + (int) e.voyageProvisionsMeals + " meals and "
                    + Units.gallonsWhole(e.voyageProvisionsLitres)
                    + " of water aboard.");
        } else if (e.raftStage >= Escape.RAFT_STAGES) {
            raftLines.add("A raft waits on the beach, "
                    + (int) e.raftSeaworthiness + "% seaworthy.");
        } else if (e.raftStage > 0) {
            raftLines.add("A raft is taking shape on the beach — stage "
                    + e.raftStage + " of " + Escape.RAFT_STAGES
                    + " (quality " + (int) e.raftQuality + "%).");
            if (!e.raftBuilderIds.isEmpty()) {
                // Everyone who has put work into it, living and here first; the dead are named as such.
                List<String> hands = new ArrayList<>(), gone = new ArrayList<>();
                for (int i = 0; i < e.raftBuilderIds.size(); i++) {
                    Person p = sim.getPerson(e.raftBuilderIds.get(i));
                    if (p == null) continue;
                    (p.alive && !p.departed ? hands : gone).add(p.firstName);
                }
                if (!hands.isEmpty()) raftLines.add("Worked on by " + Facts.join(hands) + ".");
                if (!gone.isEmpty()) raftLines.add(Facts.join(gone) + " worked on it too, before " + (gone.size() == 1 ? "leaving us" : "they were gone") + ".");
            }
        } else {
            raftLines.add("No raft yet.");
        }
        raftLines.add(count(e.raftsStarted, "raft") + " started, " + e.raftsCompleted + " finished. "
                + (e.launchesAttempted == 0 ? "None has put to sea."
                : count(e.launchesAttempted, "launch") + ": " + e.launchesDeparted + " sailed away, " + e.launchesLost
                + " lost at sea, " + e.launchesReturned + " came back, " + e.seaDeaths + " died at sea."));
        content.addView(cardWithLines(context, raftLines));

        addSection(content, context, "Signal fire & SOS");
        List<String> signalLines = new ArrayList<>();
        signalLines.add(Escape.signalSummary(sim));
        if (e.signalBuilt) {
            signalLines.add("Fuel " + (int) e.signalFuel + "%.");
        }
        signalLines.add(Escape.sosSummary(sim));
        content.addView(cardWithLines(context, signalLines));

        addSection(content, context, "Ships on the horizon");
        List<String> shipLines = new ArrayList<>();
        shipLines.add(e.shipsPassed + " ship(s) passed, "
                + e.shipsSeen + " seen.");
        if (e.shipsSeen > 0) {
            shipLines.add("Last sighting: day "
                    + dayOf(e.lastSightingMinute)
                    + " — hope moved " + signed(e.lastSightingDelta) + ".");
        }
        shipLines.add(sim.outside.planesSeen + " plane(s) seen and gone.");
        content.addView(cardWithLines(context, shipLines));

        addSection(content, context, "Those who sailed away");
        List<Person> departed = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.departed) {
                departed.add(p);
            }
        }
        if (departed.isEmpty()) {
            addBody(content, context, "No one has left the island yet.");
        } else {
            for (Person p : departed) {
                addPersonRow(nav, content, p,
                        " — sailed away day " + dayOf(p.departedMinute) + ".");
            }
        }
        addCategoriesLine(nav, content, context, "Raft", "Signal", "Ship", "Leaving");
        CodexEntity.allData(nav, content, "All data", sim.escape);
    }

    // ---------------------------------------------------------------- Knowledge
    // Inventory rows 215-219. Spec: MainActivity.renderKnowledge (3832-3911).
    // Key number: crafts known count (Crafts whose Knowledge.status is KNOWN).

    public static void renderKnowledge(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        int known = 0;
        int lost = 0;
        int partial = 0;
        for (Knowledge.Craft c : Knowledge.Craft.values()) {
            Knowledge.Status s = sim.knowledge.status(sim, c);
            if (s == Knowledge.Status.KNOWN) {
                known++;
            } else if (s == Knowledge.Status.LOST) {
                lost++;
            } else if (s == Knowledge.Status.PARTIAL) {
                partial++;
            }
        }
        addHeader(nav, content, sim, "What they know", "knowledge",
                "Crafts known", String.valueOf(known),
                CodexTheme.TEXT_PRIMARY,
                sim.knowledge.books.size() + " book"
                        + (sim.knowledge.books.size() == 1 ? "" : "s"),
                lost + " craft" + (lost == 1 ? "" : "s") + " lost",
                partial + " partly known");
        addBody(content, context,
                "Knowledge lives in people here, not in books — and people die. "
                        + "A craft with no living knower is lost unless someone "
                        + "watched closely enough, or a book holds a copy.");

        addSection(content, context, "Crafts");
        List<String> craftLines = new ArrayList<>();
        for (Knowledge.Craft c : Knowledge.Craft.values()) {
            Knowledge.Status s = sim.knowledge.status(sim, c);
            StringBuilder line = new StringBuilder(c.display + " — ");
            if (s == Knowledge.Status.KNOWN) {
                List<String> knowers = new ArrayList<>();
                for (Person p : sim.alivePeople()) {
                    if (sim.knowledge.level(p.id, c) >= 50) {
                        knowers.add(p.firstName);
                    }
                }
                line.append("known by ").append(knowers.isEmpty() ? "no one"
                        : String.join(", ", knowers));
            } else if (s == Knowledge.Status.BOOK) {
                line.append("no living knower — a book holds it");
            } else if (s == Knowledge.Status.PARTIAL) {
                line.append("no one knows it fully — fragments remain");
            } else if (s == Knowledge.Status.LOST) {
                line.append("lost");
            } else {
                line.append("never known");
            }
            line.append(".");
            craftLines.add(line.toString());
        }
        content.addView(cardWithLines(context, craftLines));

        addSection(content, context, "Books");
        if (sim.knowledge.books.isEmpty()) {
            addBody(content, context, "No books left.");
        } else {
            List<String> bookLines = new ArrayList<>();
            for (Knowledge.Book b : sim.knowledge.books) {
                bookLines.add(b.title + " (" + b.craft.display
                        + ") — condition " + (int) b.condition + "%.");
            }
            content.addView(cardWithLines(context, bookLines));
        }

        addSection(content, context, "Knowers");
        for (Person p : sim.alivePeople()) {
            List<String> knownList = new ArrayList<>();
            List<String> partialList = new ArrayList<>();
            for (Knowledge.Craft c : Knowledge.Craft.values()) {
                double lv = sim.knowledge.level(p.id, c);
                if (lv >= 50) {
                    knownList.add(c.display);
                } else if (lv >= 10) {
                    partialList.add(c.display);
                }
            }
            if (knownList.isEmpty() && partialList.isEmpty()) {
                continue;
            }
            StringBuilder sb = new StringBuilder(" — knows ");
            sb.append(knownList.isEmpty() ? "nothing yet" : String.join(", ", knownList));
            if (!partialList.isEmpty()) {
                sb.append("; partly knows ").append(String.join(", ", partialList));
            }
            sb.append(".");
            addPersonRow(nav, content, p, sb.toString());
        }
        addCategoriesLine(nav, content, context, "Craft", "Book", "Lost");
        CodexEntity.allData(nav, content, "All data", sim.knowledge);
    }

    // --------------------------------------------------------------- IslandPast
    // Inventory rows 220-228. Spec: MainActivity.renderIslandPast (4715-4852).
    // Key number: ruins discovered count (IslandPast.ruinsDiscovered).

    public static void renderIslandPast(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        IslandPast past = sim.islandPast;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Ruins", past.ruinsFound
                ? "Found day " + dayOf(past.ruinsMinute) : "Not found yet"));
        info.add(row("Carvings", past.carvingsFound.size() + " of "
                + IslandPast.CARVINGS.length + " found"));
        info.add(row("Old bones", past.bonesFound + " set(s) found, "
                + past.bonesBuried + " buried"));
        info.add(row("The castaway before", past.predecessorCampFound
                ? past.messageLinesRevealed + " of " + IslandPast.PREDECESSOR_MESSAGE.length
                        + " lines read" : "Camp not found yet"));
        info.add(row("The wreck's story", past.wreckPiecesFound + " of "
                + IslandPast.WRECK_PIECES.length + " pieces found"));
        if (sim.aliveCount() == 0) {
            info.add(row("After the end", "Day " + past.daysAfterLastDeath));
        }
        addHeader(nav, content, sim, "The island's past", "past",
                "Ruins discovered", String.valueOf(past.ruinsDiscovered),
                CodexTheme.TEXT_PRIMARY,
                past.carvingsFound.size() + " of " + IslandPast.CARVINGS.length + " carvings",
                past.wreckPiecesFound + " of " + IslandPast.WRECK_PIECES.length + " wreck pieces",
                past.bonesFound + " set" + (past.bonesFound == 1 ? "" : "s") + " of old bones");
        addInfobox(content, context, info);
        addBody(content, context,
                "This island was not empty when the ten arrived. Old stone, old bones, "
                        + "a camp someone else made and left, and the wreck itself — each with "
                        + "a story the camp pieces together as it finds it.");

        addSection(content, context, "The old ruins");
        if (!past.ruinsFound) {
            addBody(content, context, "No ruins found yet. Someone walking the jungle "
                    + "may find old stone one day — low walls, a hearth, steps going nowhere.");
        } else {
            Person finder = past.ruinsDiscovererId >= 0
                    ? sim.getPerson(past.ruinsDiscovererId) : null;
            List<String> lines = new ArrayList<>();
            lines.add("Old stone in the jungle — low walls, a hearth, "
                    + "steps going nowhere. Found day " + dayOf(past.ruinsMinute)
                    + (finder == null ? "." : " by " + finder.firstName + ".")
                    + " People lived here once, long ago.");
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Old carvings");
        if (past.carvingsFound.isEmpty()) {
            addBody(content, context, "No old carvings found yet — marks cut into stone, "
                    + "a count of something, a face, waiting in the jungle and the ruins.");
        } else {
            List<String> lines = new ArrayList<>();
            for (String c : past.carvingsFound) {
                lines.add("• " + c + ".");
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Old bones");
        if (past.bonesFound == 0) {
            addBody(content, context, "No old bones found yet. Someone died here, long "
                    + "before the ten arrived — the camp will find them one day, by the ruins.");
        } else {
            List<String> lines = new ArrayList<>();
            lines.add(past.bonesFound + " set(s) of old bones found by the ruins, "
                    + past.bonesBuried + " buried with stones on top, because someone should.");
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "The castaway before");
        if (!past.predecessorCampFound) {
            addBody(content, context, "No trace of the one who was here before — yet. "
                    + "A fire ring long cold, a shelter fallen in, and a message carved in wood "
                    + "are still out there to be found.");
        } else {
            LinearLayout camp = CodexWidgets.entryCard(context);
            Person finder = past.predecessorCampDiscovererId >= 0
                    ? sim.getPerson(past.predecessorCampDiscovererId) : null;
            addBody(camp, context, "A camp that is not theirs: a fire ring long cold, "
                    + "a shelter fallen in, a rusted knife — found day "
                    + dayOf(past.predecessorCampMinute)
                    + (finder == null ? "." : " by " + finder.firstName + "."));
            List<String> lines = past.revealedMessageLines();
            if (lines.isEmpty()) {
                addBody(camp, context, "The message carved in the wood has not been "
                        + "read yet — a line at a time, days apart.");
            } else {
                for (int i = 0; i < lines.size(); i++) {
                    addBody(camp, context,
                            "Line " + (i + 1) + ": \"" + lines.get(i) + "\"");
                }
                if (lines.size() < IslandPast.PREDECESSOR_MESSAGE.length) {
                    addSmall(camp, context, "More of the message is still to be read — "
                            + (IslandPast.PREDECESSOR_MESSAGE.length - lines.size())
                            + " line(s) left.");
                }
            }
            content.addView(camp);
        }

        addSection(content, context, "The wreck's story");
        List<String> pieces = past.wreckStoryLines();
        if (pieces.isEmpty()) {
            addBody(content, context, "The boat they arrived on has no story yet — "
                    + "nothing of it has washed up. Six pieces are out there to be found.");
        } else {
            LinearLayout wreck = CodexWidgets.entryCard(context);
            for (int i = 0; i < pieces.size(); i++) {
                addBody(wreck, context, "Piece " + (i + 1) + ": " + pieces.get(i) + ".");
            }
            if (past.wreckPiecesFound >= IslandPast.WRECK_PIECES.length) {
                addBody(wreck, context, "The story is whole now: the boat was the MARISOL.");
            } else {
                addSmall(wreck, context, (IslandPast.WRECK_PIECES.length - pieces.size())
                        + " piece(s) of the story still to be found.");
            }
            content.addView(wreck);
        }

        addSection(content, context, "After the end");
        if (sim.aliveCount() > 0) {
            addBody(content, context, "The living are still here, so this part of the "
                    + "story has not been written yet. When the last person dies, the island "
                    + "keeps going without them — and this page will say what it does.");
        } else {
            List<String> lines = new ArrayList<>();
            lines.add(past.emptyIslandSummary(sim));
            lines.add("The weather still turns, the forest still grows, "
                    + "the graves settle into the ground one by one. The log is still being written.");
            content.addView(cardWithLines(context, lines));
            content.addView(CodexWidgets.chip(context, "Read the log",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_LOG, 0);
                        }
                    }));
        }
        addCategoriesLine(nav, content, context, "Ruins", "Wreck", "Past");
        CodexEntity.allData(nav, content, "All data", sim.islandPast);
    }

    // ------------------------------------------------------------------ Beyond
    // Inventory rows 229-237. Spec: MainActivity.renderBeyond (3667-3832).
    // Key number: trips completed — the real counter BeyondIsland.tripsTaken.

    public static void renderBeyond(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        BeyondIsland b = sim.beyondIsland;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Distance", "On the horizon"));
        info.add(row("Status", b.secondIslandSighted
                ? "Seen clearly day " + dayOf(b.secondIslandMinute)
                : "Too far to swim to"));
        info.add(row("Canoe", b.canoeBuilt ? "A canoe waits on the beach"
                : b.canoeProgress > 0 ? "Being built (" + (int) b.canoeProgress + "%)"
                : "No canoe yet"));
        info.add(row("Canoe trips", String.valueOf(b.tripsTaken)));
        info.add(row("Strangers", String.valueOf(b.strangersArrived)));
        addHeader(nav, content, sim, "The far island", "beyond",
                "Canoe trips", String.valueOf(b.tripsTaken),
                CodexTheme.STAT_WATER,
                b.secondIslandSighted ? "Seen clearly" : "Not really seen yet",
                b.canoeBuilt ? "Canoe waits on the beach" : "No canoe yet",
                b.strangersArrived + " stranger" + (b.strangersArrived == 1 ? "" : "s"));
        addInfobox(content, context, info);
        addBody(content, context,
                "There is another island out there — low and green on the horizon, "
                        + "with its own beach and its own birds. It has been there since "
                        + "the first morning, whether anyone was looking or not. It is too "
                        + "far to swim to, and it is not a way home: nobody has ever been "
                        + "rescued from this island, and the far island is a place, not an exit.");
        if (!b.secondIslandSighted) {
            addBody(content, context,
                    "Nobody has really looked at it yet. One clear morning, someone will.");
        }

        addSection(content, context, "The canoe");
        List<String> canoeLines = new ArrayList<>();
        if (b.canoeBuilt) {
            Structure c = BeyondIsland.canoeStructure(sim);
            canoeLines.add("A dugout canoe waits on the beach"
                    + (c == null ? "." : ", condition " + (int) c.condition + "%.")
                    + " On a calm day, two people can paddle it to the far island and be back by dusk.");
        } else if (b.canoeProgress > 0) {
            Person builder = sim.getPerson(b.canoeBuilderId);
            canoeLines.add("A canoe is taking shape on the beach — "
                    + (int) b.canoeProgress + "% hollowed"
                    + (builder == null ? "." : ", worked by " + builder.firstName + "."));
        } else {
            canoeLines.add("No canoe yet."
                    + (b.secondIslandSighted
                            ? " Someone will have to hollow a driftwood log for it — days of work by the camp's best tool-maker."
                            : " The far island has to be really seen first."));
        }
        canoeLines.add(b.canoesBuilt + " canoe(s) built, "
                + b.canoesBroken + " broken or lost.");
        content.addView(cardWithLines(context, canoeLines));

        addSection(content, context, "Canoe trips");
        if (b.trips.isEmpty()) {
            addBody(content, context, "No one has paddled to the far island yet.");
        } else {
            List<String> tripLines = new ArrayList<>();
            for (int i = b.trips.size() - 1; i >= 0 && i >= b.trips.size() - 20; i--) {
                BeyondIsland.Trip t = b.trips.get(i);
                Person a = sim.getPerson(t.aId);
                Person bb = sim.getPerson(t.bId);
                String names = (a == null ? "Someone" : a.firstName)
                        + " and " + (bb == null ? "someone" : bb.firstName);
                String what;
                if ("fruit".equals(t.outcome) || "fish".equals(t.outcome)) {
                    what = "came back with " + t.mealsBrought + " meals of " + t.outcome;
                } else if ("turned-back".equals(t.outcome)) {
                    what = "turned back in a rising sea";
                } else if ("lost".equals(t.outcome)) {
                    what = "was lost — the canoe never came home";
                } else if ("injury".equals(t.outcome)) {
                    what = "came back hurt, in a tipped canoe";
                } else if ("scare".equals(t.outcome)) {
                    what = "came back, but the canoe cracked";
                } else {
                    what = "came back with nothing but the trip";
                }
                tripLines.add("Day " + t.day + " — " + names + " " + what + ".");
            }
            content.addView(cardWithLines(context, tripLines));
            addBody(content, context, b.tripsTaken + " trip(s): "
                    + b.tripsTurnedBack + " turned back, " + b.tripsLost + " lost, "
                    + b.tripInjuries + " injury(ies), " + b.mealsFromTrips
                    + " meals brought back.");
        }

        addSection(content, context, "Missing at sea");
        List<Person> missing = BeyondIsland.missingPeople(sim);
        if (missing.isEmpty()) {
            addBody(content, context, "No one is missing.");
        } else {
            for (Person p : missing) {
                addPersonRow(nav, content, p,
                        " — lost on the way to the far island, and not yet home.");
            }
        }

        addSection(content, context, "Signs of other people");
        List<String> signLines = new ArrayList<>();
        signLines.add(b.smokeSightings + " smoke column(s) seen on the far island, "
                + b.beachedCanoes + " broken canoe(s) washed up, "
                + b.messagesFound + " carved message(s) found.");
        if (b.farContactMade) {
            signLines.add("The camp has met someone on the far island face to face — they are not alone over there.");
        } else if (b.smokeSightings + b.beachedCanoes + b.messagesFound == 0) {
            signLines.add("Nothing yet — no smoke, no wreckage, no word. The far island keeps its silence.");
        }
        content.addView(cardWithLines(context, signLines));

        addSection(content, context, "Strangers from the far island");
        if (b.arrivals.isEmpty()) {
            addBody(content, context, "No one has arrived from the far island yet.");
        } else {
            for (int id : b.arrivals) {
                Person p = sim.getPerson(id);
                if (p == null) {
                    continue;
                }
                addPersonRow(nav, content, p, p.alive ? " — arrived from the far island."
                        : " — arrived from the far island, died day "
                        + dayOf(p.deathMinute) + ".");
            }
        }

        addSection(content, context, "What happened here");
        List<EventLog.Entry> here = new ArrayList<>();
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (e.text != null) {
                String low = e.text.toLowerCase(java.util.Locale.US);
                if (low.contains("far island") || low.contains("canoe")) {
                    here.add(e);
                }
            }
        }
        if (here.isEmpty()) {
            addBody(content, context, "Nothing in the log mentions the far island yet.");
        } else {
            addLogLines(nav, sim, content, here, 20);
        }
        addCategoriesLine(nav, content, context, "Far island", "Canoe", "Horizon");
        CodexEntity.allData(nav, content, "All data", sim.beyondIsland);
    }

    // -------------------------------------------------------------- GreatWorks
    // Inventory rows 238-242. Spec: MainActivity.renderGreatWorks (3911-4011).
    // Key number: projects completed — the real counter GreatWorks.projectsCompleted.

    public static void renderGreatWorks(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        GreatWorks g = sim.greatWorks;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Projects", g.projectsStarted + " started, "
                + g.projectsCompleted + " finished"));
        info.add(row("The chronicle", g.chronicleEntries + " entries"
                + (g.chronicleVolume > 1 ? ", volume " + g.chronicleVolume : "")));
        info.add(row("Time capsules", String.valueOf(g.capsulesSealed) + " sealed"));
        addHeader(nav, content, sim, "Great works", "works",
                "Projects finished", String.valueOf(g.projectsCompleted),
                CodexTheme.TEXT_PRIMARY,
                g.projectsStarted + " started",
                g.chronicleEntries + " chronicle entries",
                g.capsulesSealed + " capsule" + (g.capsulesSealed == 1 ? "" : "s") + " sealed");
        addInfobox(content, context, info);
        addBody(content, context,
                "Some things take longer than a life. A stone wall, a terraced hill, "
                        + "a grove planted for grandchildren, a temple, a road, a boat built "
                        + "over years — each one started by somebody, and finished, if it is "
                        + "finished at all, by somebody else. And the chronicle: the book of "
                        + "the island, written down so nothing that happened is lost.");

        addSection(content, context, "The projects");
        if (g.projects.isEmpty()) {
            addBody(content, context, "No great work has been started yet. "
                    + "When the camp is fed and settled, someone will lay the first stone.");
        } else {
            for (GreatWorks.Project p : g.projects) {
                LinearLayout card = CodexWidgets.entryCard(context);
                StringBuilder sb = new StringBuilder();
                sb.append(p.name).append(" — started day ").append(p.startDay + 1)
                        .append(" by ").append(p.starterName).append(". ");
                if (p.completed) {
                    Person fin = p.completedById >= 0 ? sim.getPerson(p.completedById) : null;
                    sb.append("Finished day ").append(p.completedDay + 1)
                            .append(fin == null ? "." : " by " + fin.firstName + ".");
                } else if (p.paused) {
                    sb.append("Paused at ").append((int) Math.round(p.progress() * 100))
                            .append("% — too few hands, or too little food.");
                } else {
                    sb.append((int) Math.round(p.progress() * 100)).append("% done.");
                }
                if (p.starterDeathNoted) {
                    sb.append(" Its starter died before it was finished, and the camp carries it on.");
                }
                if (!p.builders.isEmpty()) {
                    sb.append(" Worked on by ");
                    for (int i = 0; i < p.builders.size(); i++) {
                        Person b = sim.getPerson(p.builders.get(i));
                        if (i > 0) {
                            sb.append(i == p.builders.size() - 1 ? " and " : ", ");
                        }
                        sb.append(b == null ? "someone" : b.firstName);
                    }
                    sb.append(".");
                }
                addBody(card, context, sb.toString());
                content.addView(card);
            }
        }

        addSection(content, context, "The chronicle");
        if (g.chronicleTexts.isEmpty()) {
            addBody(content, context, "Nothing written yet. The first book is still unwritten.");
        } else {
            addBody(content, context, "The book of the island holds "
                    + g.chronicleEntries + " entries"
                    + (g.chronicleVolume > 1
                            ? " across " + (g.chronicleVolume - 1) + " finished volume(s)" : "")
                    + ". The latest:");
            List<String> latest = new ArrayList<>();
            for (int i = g.chronicleTexts.size() - 1;
                    i >= 0 && i >= g.chronicleTexts.size() - 10; i--) {
                latest.add("“" + g.chronicleTexts.get(i) + "”");
            }
            content.addView(cardWithLines(context, latest));
        }

        addSection(content, context, "Time capsules");
        boolean anyCapsule = false;
        for (GreatWorks.Project p : g.projects) {
            if (p.kind != GreatWorks.Kind.TIME_CAPSULE) {
                continue;
            }
            anyCapsule = true;
            LinearLayout card = CodexWidgets.entryCard(context);
            StringBuilder sb = new StringBuilder();
            sb.append(p.name).append(" — sealed day ").append(p.startDay + 1)
                    .append(", to be opened day ").append(p.capsuleOpenDay + 1).append(". Inside: ");
            for (int i = 0; i < p.capsuleContents.size(); i++) {
                if (i > 0) {
                    sb.append(i == p.capsuleContents.size() - 1 ? " and " : ", ");
                }
                sb.append(p.capsuleContents.get(i));
            }
            sb.append(".");
            addBody(card, context, sb.toString());
            content.addView(card);
        }
        if (!anyCapsule) {
            addBody(content, context, "No time capsule has been sealed yet. "
                    + "One day, someone will bury a box of the island's things for people not yet born.");
        }
        CodexEntity.allData(nav, content, "All data", sim.greatWorks);
    }

    // --------------------------------------------------------------------- Play
    // Inventory rows 243-248. Spec: MainActivity.renderPlay (4011-4119).
    // Key number: play events count — the real counter Play.playEvents()
    // (games + contests + pranks + jokes + kids' games + gambles).

    public static void renderPlay(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Play p = sim.play;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Games invented", String.valueOf(p.gamesInvented)));
        info.add(row("Contests held", String.valueOf(p.contestsHeld)));
        info.add(row("Pranks played", String.valueOf(p.pranksPlayed)));
        info.add(row("Quiet moments", String.valueOf(p.beautyMoments)));
        info.add(row("Games passed down", String.valueOf(p.gamesPassedDown)));
        info.add(row("Jokes told", String.valueOf(p.jokesTold)));
        info.add(row("Shell gambles", String.valueOf(p.gamblesHeld)));
        addHeader(nav, content, sim, "Play", "play",
                "Play events", String.valueOf(p.playEvents()),
                CodexTheme.STAT_ENERGY,
                p.gamesInvented + " game" + (p.gamesInvented == 1 ? "" : "s") + " invented",
                p.contestsHeld + " contest" + (p.contestsHeld == 1 ? "" : "s"),
                p.beautyMoments + " quiet moment" + (p.beautyMoments == 1 ? "" : "s"));
        addInfobox(content, context, info);
        addBody(content, context,
                "Not everything on the island is survival. Somebody invents a game, "
                        + "and it gets played until everyone knows the rules. Somebody "
                        + "challenges somebody else to a race, or a wrestle, or a swim. "
                        + "Somebody plays a prank, and the camp laughs or it does not. "
                        + "And sometimes somebody just stops, looks at the island, and "
                        + "notices how beautiful it is.");

        addSection(content, context, "The games");
        if (p.games.isEmpty()) {
            addBody(content, context, "No game has been invented yet. "
                    + "Somebody will think of one, sooner or later, when there is a quiet hour.");
        } else {
            for (Play.Game g : p.games) {
                LinearLayout card = CodexWidgets.entryCard(context);
                Person inventor = sim.getPerson(g.inventorId);
                StringBuilder sb = new StringBuilder();
                sb.append(g.name).append(" — invented day ")
                        .append(dayOf(g.inventedMinute))
                        .append(inventor == null ? "." : " by " + inventor.firstName + ".");
                if (g.rules != null && !g.rules.isEmpty()) {
                    sb.append(" ").append(g.rules);
                }
                if (g.timesPlayed > 0) {
                    sb.append(" Played ").append(g.timesPlayed)
                            .append(g.timesPlayed == 1 ? " time." : " times.");
                }
                addBody(card, context, sb.toString());
                content.addView(card);
            }
        }

        addSection(content, context, "The contests");
        if (p.contests.isEmpty()) {
            addBody(content, context, "No contest has been held yet.");
        } else {
            List<String> lines = new ArrayList<>();
            for (int i = p.contests.size() - 1; i >= 0 && i >= p.contests.size() - 20; i--) {
                Play.Contest c = p.contests.get(i);
                Person winner = sim.getPerson(c.winnerId);
                lines.add("Day " + dayOf(c.minute) + " — "
                        + (c.type == null ? "contest" : c.type)
                        + ", won by " + (winner == null ? "someone" : winner.firstName) + ".");
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "The pranks");
        if (p.pranks.isEmpty()) {
            addBody(content, context, "No prank has been played yet.");
        } else {
            List<String> lines = new ArrayList<>();
            for (int i = p.pranks.size() - 1; i >= 0 && i >= p.pranks.size() - 20; i--) {
                Play.Prank pr = p.pranks.get(i);
                Person joker = sim.getPerson(pr.pranksterId);
                Person target = sim.getPerson(pr.targetId);
                StringBuilder sb = new StringBuilder();
                sb.append("Day ").append(dayOf(pr.minute)).append(" — ");
                sb.append(joker == null ? "Someone" : joker.firstName);
                sb.append(" played a prank on ")
                        .append(target == null ? "someone" : target.firstName);
                if (pr.reaction != null && !pr.reaction.isEmpty()) {
                    sb.append(". ").append(pr.reaction);
                }
                lines.add(sb.toString());
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Shell gambling");
        boolean anyStakes = false;
        for (Map.Entry<Integer, Integer> e : p.shellStakes.entrySet()) {
            if (e.getValue() != null && e.getValue() > 0) {
                anyStakes = true;
            }
        }
        if (!anyStakes) {
            addBody(content, context, "Nobody holds any shells from gambling yet. "
                    + "Shells are the island's small change, and a shell tossed well can win a few.");
        } else {
            List<String> lines = new ArrayList<>();
            for (Map.Entry<Integer, Integer> e : p.shellStakes.entrySet()) {
                if (e.getValue() == null || e.getValue() <= 0) {
                    continue;
                }
                Person holder = sim.getPerson(e.getKey());
                lines.add((holder == null ? "Someone" : holder.firstName)
                        + " holds " + e.getValue()
                        + (e.getValue() == 1 ? " shell." : " shells."));
            }
            content.addView(cardWithLines(context, lines));
        }
        CodexEntity.allData(nav, content, "All data", sim.play);
    }

    // --------------------------------------------------------------- MindDepths
    // Inventory rows 249-258. Spec: MainActivity.renderMindDepths (4119-4279).
    // Key number: people currently affected — conditions not yet recovered,
    // counted exactly as the spec counts them (active).
    // Tone: every line below is verbatim from the spec (v1.8.3 tone audit);
    // only the styling changed.

    /** Plain words for a condition kind — verbatim from MainActivity.mindKindWords. */
    private static String mindKindWords(MindDepths.Condition c) {
        if (MindDepths.PTSD.equals(c.kind)) {
            return "carrying what happened after a death";
        }
        if (MindDepths.POSTPARTUM.equals(c.kind)) {
            return "struggling since the baby came";
        }
        if (MindDepths.SCHIZOPHRENIA.equals(c.kind)) {
            return "hearing voices no one else hears";
        }
        if (MindDepths.BIPOLAR.equals(c.kind)) {
            return c.phase == 1 ? "moods running in seasons, in a high-energy stretch"
                    : "moods running in seasons, in a low stretch";
        }
        return "carrying something hard";
    }

    public static void renderMindDepths(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        MindDepths m = sim.mindDepths;
        int active = 0;
        for (MindDepths.Condition c : m.conditions) {
            if (!c.recovered) {
                active++;
            }
        }
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Carrying now", String.valueOf(active)));
        info.add(row("Came through", String.valueOf(m.recoveries)));
        info.add(row("Panics", String.valueOf(m.panics)));
        info.add(row("Healing rites", String.valueOf(m.faithHealings)));
        info.add(row("Philosophers", String.valueOf(m.philosophers)));
        info.add(row("Debates", String.valueOf(m.debates)));
        info.add(row("Schisms", String.valueOf(m.schisms)));
        info.add(row("Claims tested", String.valueOf(m.scienceTests)));
        addHeader(nav, content, sim, "Mind's depths", "mind",
                "Carrying now", String.valueOf(active),
                CodexTheme.STAT_DANGER,
                m.recoveries + " came through",
                m.panics + " panic" + (m.panics == 1 ? "" : "s"),
                m.debates + " debate" + (m.debates == 1 ? "" : "s"));
        addInfobox(content, context, info);
        addBody(content, context,
                "The island does not only wear on the body. Somebody carries "
                        + "what happened after a death and startles at sounds that mean "
                        + "nothing. A new mother loves her baby and struggles, both at "
                        + "once. Somebody hears voices no one else hears and is still the "
                        + "same person. Moods run in seasons. Fear moves through the camp "
                        + "like weather. And out of all of it, somebody starts asking why — "
                        + "and the camp starts answering, badly and honestly.");

        addSection(content, context, "Carrying now");
        if (active == 0) {
            addBody(content, context, "Nobody is carrying anything heavy in their mind right now. "
                    + "That will not last forever — the island sees to that.");
        } else {
            List<String> lines = new ArrayList<>();
            for (MindDepths.Condition c : m.conditions) {
                if (c.recovered) {
                    continue;
                }
                Person p = sim.getPerson(c.personId);
                StringBuilder sb = new StringBuilder();
                sb.append(p == null ? "Someone" : p.firstName).append(" — ");
                sb.append(mindKindWords(c)).append(", since day ")
                        .append(dayOf(c.onsetMinute)).append(". ");
                sb.append(c.severity >= 60 ? "It is heavy right now."
                        : c.severity >= 30 ? "It is there most days."
                        : "It is easing, slowly.");
                lines.add(sb.toString());
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Came through");
        boolean anyRecovered = false;
        for (MindDepths.Condition c : m.conditions) {
            if (c.recovered) {
                anyRecovered = true;
            }
        }
        if (!anyRecovered) {
            addBody(content, context, "Nobody has come through a hard time yet. "
                    + "Time and company are the only cure the island offers, and they are slow.");
        } else {
            List<String> lines = new ArrayList<>();
            for (MindDepths.Condition c : m.conditions) {
                if (!c.recovered) {
                    continue;
                }
                Person p = sim.getPerson(c.personId);
                lines.add((p == null ? "Someone" : p.firstName) + " — " + mindKindWords(c)
                        + ", and came through it, with help, by day "
                        + dayOf(c.recoveryMinute) + ".");
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Panics");
        if (m.panicsList.isEmpty()) {
            addBody(content, context, "No fear has swept the camp yet.");
        } else {
            List<String> lines = new ArrayList<>();
            for (int i = m.panicsList.size() - 1; i >= 0 && i >= m.panicsList.size() - 10; i--) {
                MindDepths.Panic pa = m.panicsList.get(i);
                lines.add("Day " + dayOf(pa.startMinute)
                        + " — a fear spread through the camp: " + pa.topic + ". "
                        + (pa.active ? "It is still moving through the camp."
                        : "It faded after " + pa.durationDays
                        + (pa.durationDays == 1 ? " day." : " days.")));
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Faith healing");
        if (m.healings.isEmpty()) {
            addBody(content, context, "No healing rite has been held yet.");
        } else {
            List<String> lines = new ArrayList<>();
            for (int i = m.healings.size() - 1; i >= 0 && i >= m.healings.size() - 10; i--) {
                MindDepths.FaithHealing h = m.healings.get(i);
                Person patient = sim.getPerson(h.patientId);
                Person healer = sim.getPerson(h.healerId);
                lines.add("Day " + dayOf(h.minute)
                        + " — " + (healer == null ? "Someone" : healer.firstName)
                        + " held " + (h.rite == null ? "a rite" : h.rite)
                        + " for " + (patient == null ? "someone" : patient.firstName)
                        + ", and it " + (h.helped ? "helped, a little."
                        : "did not help. They were grateful for the trying, even so."));
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "The first philosopher");
        if (m.philosopher == null) {
            addBody(content, context, "Nobody has asked the camp why yet.");
        } else {
            Person phil = sim.getPerson(m.philosopher.personId);
            addBody(content, context, "Day " + dayOf(m.philosopher.minute)
                    + " — " + (phil == null ? "Someone" : phil.firstName)
                    + " asked the camp: " + m.philosopher.question
                    + " Nobody had an answer. That was the beginning of something.");
        }

        addSection(content, context, "Debates");
        if (m.debatesList.isEmpty()) {
            addBody(content, context, "No debate has been held yet.");
        } else {
            List<String> lines = new ArrayList<>();
            for (int i = m.debatesList.size() - 1; i >= 0 && i >= m.debatesList.size() - 10; i--) {
                MindDepths.Debate d = m.debatesList.get(i);
                Person a = sim.getPerson(d.aId);
                Person b = sim.getPerson(d.bId);
                lines.add("Day " + dayOf(d.minute)
                        + " — " + (a == null ? "Someone" : a.firstName) + " and "
                        + (b == null ? "someone" : b.firstName)
                        + " argued about " + d.question + ". Neither won. Both thought harder.");
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Schisms");
        if (m.schismsList.isEmpty()) {
            addBody(content, context, "The camp has not split over a belief yet.");
        } else {
            List<String> lines = new ArrayList<>();
            for (int i = m.schismsList.size() - 1; i >= 0 && i >= m.schismsList.size() - 10; i--) {
                MindDepths.Schism s = m.schismsList.get(i);
                lines.add("Day " + dayOf(s.minute)
                        + " — the camp split over '" + s.belief + "'. "
                        + s.leavers.size() + (s.leavers.size() == 1 ? " person left" : " people left")
                        + " to hold the new belief. They still share the fire.");
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Science");
        if (m.scienceTests == 0) {
            addBody(content, context, "Nobody has tested a belief yet — only held it.");
        } else {
            addBody(content, context, "Someone kept count of the healing rites: "
                    + m.scienceFindings + ". The rite helps sometimes. "
                    + "Knowing that is worth more than believing it always does.");
        }
        CodexEntity.allData(nav, content, "All data", sim.mindDepths);
    }

    // ------------------------------------------------------------------ SkyTime
    // Inventory rows 259-263. Spec: MainActivity.renderSkyTime (4585-4702).
    // Key number: the day number (sim.dayNumber() + 1). The spec computes
    // no "next solstice" value — solstices are fixed days of the year
    // (SkyTime.JUNE_SOLSTICE_DOY / DECEMBER_SOLSTICE_DOY, package-private
    // constants, no next-solstice accessor) — so the day number leads,
    // per doc 9.2 (progress / days), with solstices held as a chip and in
    // the infobox.

    public static void renderSkyTime(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        SkyTime s = sim.skyTime;
        Person navPerson = s.hasNavigator(sim) ? sim.getPerson(s.navigatorId(sim)) : null;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Eclipses seen", String.valueOf(s.eclipsesSeen)));
        info.add(row("Comets seen", String.valueOf(s.cometsSeen)));
        info.add(row("Meteor showers", String.valueOf(s.meteorShowers)));
        info.add(row("Solstices held", String.valueOf(s.solsticesHeld)));
        info.add(row("Great storms", String.valueOf(s.stormsSurvived)));
        info.add(row("Volcano stirrings", String.valueOf(s.volcanoStirrings)));
        info.add(row("New land", String.valueOf(s.newLandFormed)));
        info.add(row("Sea level", (s.seaLevelMm >= 0 ? "+" : "") + (int) s.seaLevelMm + " mm"));
        info.add(row("Epoch", SkyTime.epochName(sim)));
        info.add(row("Navigator", navPerson == null ? "None yet" : navPerson.firstName));
        addHeader(nav, content, sim, "Sky and deep time", "sky",
                "Day on the island", "Day " + (sim.dayNumber() + 1),
                CodexTheme.TEXT_PRIMARY,
                SkyTime.epochName(sim),
                (s.seaLevelMm >= 0 ? "+" : "") + (int) s.seaLevelMm + " mm sea level",
                s.solsticesHeld + " solstice" + (s.solsticesHeld == 1 ? "" : "s") + " held");
        addInfobox(content, context, info);
        addBody(content, context,
                "The sky keeps its own calendar. The moon darkens and comes back. "
                        + "A comet hangs for weeks and is gone. On the longest and shortest days "
                        + "the camp stops work and marks the turn of the year. And underneath it all, "
                        + "the slow things move: wet years and dry years, the sea rising a finger's "
                        + "width at a time, the volcano stirring in its sleep, new land rising from "
                        + "the water. Somebody watches all of it, night after night, until the stars "
                        + "become a map.");

        addSection(content, context, "The sky so far");
        StringBuilder sky = new StringBuilder();
        if (s.eclipsesSeen == 0 && s.cometsSeen == 0 && s.meteorShowers == 0 && s.solsticesHeld == 0) {
            sky.append("Nothing in the sky has startled the camp yet — no darkened moon, no comet, no night of falling stars. "
                    + "The solstices have not been kept yet either. Give it time; the sky does not hurry.");
        } else {
            if (s.eclipsesSeen > 0) {
                sky.append("The moon or the sun has gone dark ").append(s.eclipsesSeen)
                        .append(s.eclipsesSeen == 1 ? " time" : " times");
                if (s.lastEclipseDay >= 0) {
                    sky.append(" — the last, a ").append(s.lastEclipseKind)
                            .append(" eclipse, on day ").append(s.lastEclipseDay + 1);
                }
                sky.append(". ");
            }
            if (s.cometsSeen > 0) {
                sky.append(s.cometVisible ? "A comet hangs in the night sky now" : "A comet has come and gone")
                        .append(s.cometName != null && !s.cometName.isEmpty() ? " — " + s.cometName : "")
                        .append(". The camp has seen ").append(s.cometsSeen)
                        .append(s.cometsSeen == 1 ? " comet." : " comets. ");
            }
            if (s.meteorShowers > 0) {
                sky.append("Falling stars have filled the sky ").append(s.meteorShowers)
                        .append(s.meteorShowers == 1 ? " time. " : " times. ");
            }
            if (s.solsticesHeld > 0) {
                sky.append("The camp has kept ").append(s.solsticesHeld)
                        .append(s.solsticesHeld == 1 ? " solstice" : " solstices")
                        .append(" as holy days — the longest and shortest days, marked and remembered. ");
            }
        }
        addBody(content, context, sky.toString().trim());

        addSection(content, context, "The deep time");
        StringBuilder deep = new StringBuilder();
        deep.append("The island is in ").append(SkyTime.epochName(sim)).append(". ");
        if (s.epochsSeen > 0) {
            deep.append("Wet years and dry years have come and gone ").append(s.epochsSeen)
                    .append(s.epochsSeen == 1 ? " time" : " times")
                    .append(" — the rain and the fruit follow them. ");
        }
        if (s.seaLevelMm >= 10) {
            deep.append("The sea has risen ").append((int) s.seaLevelMm).append(" mm since the wreck. ");
            if (s.beachFlooded) {
                deep.append("The beach has flooded. ");
            }
        } else if (s.seaLevelMm <= -10) {
            deep.append("The sea has fallen ").append((int) -s.seaLevelMm).append(" mm since the wreck. ");
            if (s.newSandGained) {
                deep.append("New sand has been gained at the shore. ");
            }
        } else {
            deep.append("The sea sits about where it was when they washed up. ");
        }
        if (s.stormsSurvived > 0) {
            deep.append("The camp has lived through ").append(s.stormsSurvived)
                    .append(s.stormsSurvived == 1 ? " great storm" : " great storms")
                    .append(" — the kind that comes once in a lifetime. ");
        }
        if (s.volcanoStirrings > 0) {
            deep.append("The volcano has stirred ").append(s.volcanoStirrings)
                    .append(s.volcanoStirrings == 1 ? " time" : " times")
                    .append(", and the camp watches the smoke. ");
        }
        if (s.isletFormed) {
            deep.append(s.isletName).append(" has risen from the sea");
            if (s.isletDay >= 0) {
                deep.append(" on day ").append(s.isletDay + 1);
            }
            deep.append(" — new land, where there was only water. ");
        }
        addBody(content, context, deep.toString().trim());

        addSection(content, context, "Navigation");
        StringBuilder navSb = new StringBuilder();
        if (navPerson != null) {
            navSb.append(navPerson.firstName).append(" can read the stars and steer by them — the camp's navigator. "
                    + "A crew with ").append(navPerson.firstName).append(" aboard comes home more often. ");
        } else {
            navSb.append("Nobody can steer by the stars yet. Somebody watches the sky most nights, and is learning. ");
        }
        int learners = 0;
        for (Person p : sim.people) {
            if (p.alive && s.navigationLevel(p.id) > 0
                    && (navPerson == null || p.id != navPerson.id)) {
                learners++;
            }
        }
        if (learners > 0) {
            navSb.append(learners).append(learners == 1 ? " other person is" : " other people are")
                    .append(" learning the stars too. ");
        }
        addBody(content, context, navSb.toString().trim());
        CodexEntity.allData(nav, content, "All data", sim.skyTime);
    }

    // ----------------------------------------------------------------- Arrivals
    // Inventory rows 264-269. Spec: MainActivity.renderArrivals (4301-4425)
    // plus arrivalsPersonLine (4279-4300).
    // Key number: newcomers total — the real counter the spec computes
    // (survivors + traders + researchers + missionaries).

    /**
     * One person-page line for Arrivals: newcomers, visitors, the
     * quarantined, the departed — verbatim from
     * MainActivity.arrivalsPersonLine, kept here so the person-page
     * renderer can reuse it. Null when the person has no arrivals story.
     */
    public static String arrivalsPersonLine(Sim sim, Person p) {
        if (sim.arrivals.isQuarantined(p.id)) {
            return "Quarantined at the cove — arrived ill, kept apart so the sickness does not run through camp";
        }
        for (Arrivals.Visit v : sim.arrivals.visitors) {
            if (v.personId == p.id) {
                if ("researcher".equals(v.kind)) {
                    return "Visiting from a research vessel, studying the island before sailing on";
                }
                return "Visiting from a fishing boat, trading fish for fruit before sailing on";
            }
        }
        if (p.departed) {
            return "Left the island on a rescue ship, on day " + dayOf(p.departedMinute);
        }
        if (sim.arrivals.arrivalIds.contains(p.id)) {
            String bg = (p.background == null || p.background.isEmpty()) ? "" : " — " + p.background;
            return "Came to this island by sea, and stayed" + bg;
        }
        return null;
    }

    public static void renderArrivals(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Arrivals a = sim.arrivals;
        int total = a.survivorsArrived + a.tradersArrived + a.researchersArrived + a.missionariesArrived;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Newcomers arrived", String.valueOf(total)));
        info.add(row("Shipwreck survivors", String.valueOf(a.survivorsArrived)));
        info.add(row("Traders", String.valueOf(a.tradersArrived)));
        info.add(row("Researchers", String.valueOf(a.researchersArrived)));
        info.add(row("Missionaries", String.valueOf(a.missionariesArrived)));
        info.add(row("Navy patrols", String.valueOf(a.patrolsArrived)));
        info.add(row("Rescues offered", String.valueOf(a.rescuesOffered)));
        info.add(row("People departed", String.valueOf(a.peopleDeparted)));
        info.add(row("Trades done", String.valueOf(a.tradesDone)));
        info.add(row("Quarantined now", String.valueOf(a.quarantined.size())));
        info.add(row("Visitors now", String.valueOf(a.visitors.size())));
        addHeader(nav, content, sim, "Other people arriving", "arrivals",
                "Newcomers arrived", String.valueOf(total),
                CodexTheme.STAT_HEALTH,
                a.survivorsArrived + " shipwreck survivor" + (a.survivorsArrived == 1 ? "" : "s"),
                a.visitors.size() + " visitor" + (a.visitors.size() == 1 ? "" : "s") + " now",
                a.quarantined.size() + " quarantined now");
        addInfobox(content, context, info);
        addBody(content, context,
                "The ten were not the last people to reach this island. Wrecks wash up. "
                        + "Fishing boats pass and trade. A research vessel anchors and studies "
                        + "them for a few days. A missionary comes and stays. And one day, if the "
                        + "camp keeps a signal burning, a navy patrol comes — and every living "
                        + "adult has to choose: go home, or stay.");

        addSection(content, context, "Who has come");
        if (a.arrivalIds.isEmpty()) {
            addBody(content, context, "No one new has come to the island yet. The sea "
                    + "has brought driftwood and messages in bottles, but no people — so far.");
        } else {
            LinearLayout who = CodexWidgets.entryCard(context);
            for (int id : a.arrivalIds) {
                Person np = sim.getPerson(id);
                if (np == null) {
                    continue;
                }
                StringBuilder line = new StringBuilder("• ").append(np.firstName).append(" ").append(np.lastName);
                if (np.background != null && !np.background.isEmpty()) {
                    line.append(" — ").append(np.background);
                }
                if (np.departed) {
                    line.append(" (left on a rescue ship, day ").append(dayOf(np.departedMinute)).append(")");
                } else if (!np.alive) {
                    line.append(" (dead)");
                } else if (a.isQuarantined(np.id)) {
                    line.append(" (quarantined at the cove)");
                }
                line.append(".");
                addBody(who, context, line.toString());
                String personLine = arrivalsPersonLine(sim, np);
                if (personLine != null) {
                    addSmall(who, context, personLine + ".");
                }
            }
            content.addView(who);
        }

        addSection(content, context, "Visitors now");
        if (a.visitors.isEmpty()) {
            addBody(content, context, "No visitors on the island now. When a fishing boat "
                    + "or a research vessel is here, its people eat at the fire and sail on — "
                    + "unless one of them asks to stay.");
        } else {
            List<String> lines = new ArrayList<>();
            for (Arrivals.Visit v : a.visitors) {
                Person vp = sim.getPerson(v.personId);
                if (vp == null) {
                    continue;
                }
                lines.add("• " + vp.firstName + " " + vp.lastName
                        + ("researcher".equals(v.kind) ? " — a researcher, studying the island."
                        : " — a fisher, trading fish for fruit."));
            }
            content.addView(cardWithLines(context, lines));
        }

        addSection(content, context, "Quarantine");
        if (a.quarantined.isEmpty() && a.quarantinedTotal == 0) {
            addBody(content, context, "No one has ever been quarantined. If a newcomer "
                    + "comes ashore sick, the camp keeps them apart at the cove, eating separately, "
                    + "for fourteen days — because the last thing a small camp needs is a fever "
                    + "running through it.");
        } else {
            StringBuilder qb = new StringBuilder();
            qb.append(a.quarantinedTotal).append(a.quarantinedTotal == 1 ? " person has" : " people have")
                    .append(" been quarantined; ").append(a.quarantineReleases)
                    .append(a.quarantineReleases == 1 ? " release" : " releases")
                    .append(" so far. ");
            if (a.secondaryCases > 0) {
                qb.append("The sickness a newcomer brought ashore spread to ").append(a.secondaryCases)
                        .append(a.secondaryCases == 1 ? " other person" : " other people")
                        .append(a.quarantineSecondaryCases > 0
                                ? " (" + a.quarantineSecondaryCases + " of them from someone in quarantine)."
                                : ".");
            }
            if (!a.quarantined.isEmpty()) {
                qb.append("Quarantined at the cove now: ");
                boolean first = true;
                for (Arrivals.Quarantine q : a.quarantined) {
                    Person qp = sim.getPerson(q.personId);
                    if (qp == null) {
                        continue;
                    }
                    if (!first) {
                        qb.append(", ");
                    }
                    first = false;
                    qb.append(qp.firstName);
                }
                qb.append(".");
            }
            addBody(content, context, qb.toString().trim());
        }

        addSection(content, context, "Rescue — the choice to leave");
        if (a.rescuesOffered == 0) {
            addBody(content, context, "No rescue has ever come. A patrol ship only comes "
                    + "when the camp keeps a signal — a burning signal fire, or SOS kept clear in "
                    + "the sand — and even then it is years between ships. When one does come, "
                    + "each adult decides for themselves. Children go with their mother.");
        } else {
            StringBuilder rb = new StringBuilder();
            rb.append(a.rescuesOffered).append(a.rescuesOffered == 1 ? " rescue" : " rescues")
                    .append(" offered. ").append(a.rescueStayers)
                    .append(a.rescueStayers == 1 ? " person stayed" : " people stayed")
                    .append(", ").append(a.rescueLeavers)
                    .append(a.rescueLeavers == 1 ? " person left" : " people left")
                    .append(". The last was the ").append(a.lastRescueShip == null || a.lastRescueShip.isEmpty() ? "patrol ship" : a.lastRescueShip)
                    .append(a.lastRescueDay >= 0 ? ", on day " + (a.lastRescueDay + 1) : "")
                    .append(".");
            addBody(content, context, rb.toString());
        }
        CodexEntity.allData(nav, content, "All data", sim.arrivals);
    }

    // ------------------------------------------------------------------ Ecology
    // Inventory rows 270-278. Spec: MainActivity.renderEcology (4425-4585).
    // Key number: food-web population — the sum over all six wildlife
    // kinds (Types.Wildlife) of Ecology.effectiveTotal(sim, kind), i.e.
    // the web-modified population the engine itself computes. There is
    // no single species-count field in the spec; rats now (e.rats) is
    // the largest single population and rides in the chips and infobox.
    //
    // GATING NOTE: this renderer is written against renderEcology as
    // spec and is ready to wire when the flag flips. Sim.V18_G4_ECOLOGY
    // is false in the v1.8.6 tree (Codex-only release; G4 re-queues as
    // v1.8.7 with the rat-drain softening already in Ecology.java), so
    // the page renders the zero state until the flag turns on.

    public static void renderEcology(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Ecology e = sim.ecology;
        double webTotal = 0;
        for (Types.Wildlife w : Types.Wildlife.values()) {
            webTotal += e.effectiveTotal(sim, w);
        }
        int webPopulation = (int) Math.round(webTotal);
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Rats arrived", String.valueOf(e.ratArrivals)));
        info.add(row("Rats now", String.valueOf((int) e.rats)));
        info.add(row("Rats trapped", String.valueOf(e.ratsTrapped)));
        info.add(row("Meals rats ate", String.valueOf((int) e.ratMealsEaten)));
        info.add(row("Invasive arrivals", String.valueOf(e.invasiveArrivals)));
        info.add(row("Predator visits", String.valueOf(e.predatorEvents)));
        info.add(row("Pigs taken by predators", String.valueOf(e.pigsTakenByPredators)));
        info.add(row("Reef bleachings", String.valueOf(e.reefBleachings)));
        info.add(row("Fish lost to bleaching", String.valueOf((int) e.fishLostToBleach)));
        info.add(row("Turtle seasons", String.valueOf(e.turtleSeasons)));
        info.add(row("Turtle eggs harvested", String.valueOf((int) e.turtleEggsHarvested)));
        info.add(row("Turtle nests protected", String.valueOf(e.turtleEggsProtected)));
        info.add(row("Whales beached", String.valueOf(e.whalesBeached)));
        info.add(row("Whale meals butchered", String.valueOf((int) e.whaleMealsButchered)));
        info.add(row("Wreck-reef grown", e.wreckReefProgress >= 100 ? "a reef now" : ((int) e.wreckReefProgress + "%")));
        info.add(row("Saplings regrown", String.valueOf(e.saplingsRegrown)));
        addHeader(nav, content, sim, "Ecology as a web", "ecology",
                "Food-web population", String.valueOf(webPopulation),
                CodexTheme.STAT_HEALTH,
                (int) e.rats + " rat" + ((int) e.rats == 1 ? "" : "s") + " now",
                e.reefBleachings + " reef bleaching" + (e.reefBleachings == 1 ? "" : "s"),
                e.whalesBeached + " whale" + (e.whalesBeached == 1 ? "" : "s") + " beached");
        addInfobox(content, context, info);
        addBody(content, context,
                "The island is one food web, not a set of separate counters. "
                        + "Fish eat plankton, birds eat fish, pigs eat roots, rats eat the "
                        + "camp's stores — and each population's change shifts the others. "
                        + "A bleached reef thins the fish. A wreck slowly becomes a reef, "
                        + "and the fish come back to it. The forest that was cut grows back, "
                        + "a sapling at a time.");

        addSection(content, context, "Rats");
        if (e.ratArrivals == 0) {
            addBody(content, context, "No rats yet. They come ashore with wreckage, "
                    + "breed while there is food in the stores, and eat a little of it every "
                    + "day — until the camp traps them.");
        } else {
            StringBuilder rb = new StringBuilder();
            rb.append(e.ratArrivals).append(e.ratArrivals == 1 ? " rat colony has" : " rat colonies have")
                    .append(" come ashore with wreckage. ");
            if (e.rats > 0) {
                rb.append("There are ").append((int) e.rats).append(" rats in the stores now, eating ")
                        .append("a little of the camp's food every day. ");
            } else {
                rb.append("The camp trapped the last of them. ");
            }
            rb.append("The rats have eaten ").append((int) e.ratMealsEaten)
                    .append(" meals from the stores in all, and the camp has trapped ")
                    .append(e.ratsTrapped).append(e.ratsTrapped == 1 ? " rat." : " rats.");
            addBody(content, context, rb.toString());
        }

        addSection(content, context, "Invasive species");
        if (e.invasiveArrivals == 0) {
            addBody(content, context, "Nothing new has washed up on driftwood yet. "
                    + "When it does, it spreads through the jungle edge and thins the soil "
                    + "under it, crowding out what was there.");
        } else {
            addBody(content, context, "Driftwood brought " + e.invasiveKind
                    + " ashore, and it has spread to " + (int) e.invasiveSpread
                    + "% of its ground, thinning the jungle soil as it goes.");
        }

        addSection(content, context, "Predators");
        if (e.predatorEvents == 0 && !e.predatorActive) {
            addBody(content, context, "No predator has hunted on the island yet. "
                    + "A wild dog, a big bird, or a shark offshore — each hunts for a few "
                    + "days, takes a pig or steals food, and moves on.");
        } else {
            StringBuilder pb = new StringBuilder();
            pb.append(e.predatorEvents).append(e.predatorEvents == 1 ? " predator hunt has" : " predator hunts have")
                    .append(" happened. ");
            if (e.pigsTakenByPredators > 0) {
                pb.append(e.pigsTakenByPredators).append(e.pigsTakenByPredators == 1 ? " pig was" : " pigs were")
                        .append(" taken. ");
            }
            if (e.predatorActive) {
                pb.append("A ").append(e.predatorKind).append(" is hunting on the island now.");
            }
            addBody(content, context, pb.toString().trim());
        }

        addSection(content, context, "Reef bleaching");
        if (e.reefBleachings == 0) {
            addBody(content, context, "The reef has never bleached. In warm water it "
                    + "can — the coral goes white, the fish leave the shallows, and the "
                    + "fishing is poor for a season, until the reef comes back.");
        } else {
            StringBuilder bb = new StringBuilder();
            bb.append("The reef has bleached ").append(e.reefBleachings)
                    .append(e.reefBleachings == 1 ? " time. " : " times. ");
            bb.append((int) e.fishLostToBleach).append(" fish were lost to bleaching in all. ");
            if (e.bleachingActive) {
                bb.append("It is bleached now — the coral white, the shallows quiet.");
            } else {
                bb.append("The reef has recovered, for now.");
            }
            addBody(content, context, bb.toString());
        }

        // v2.0 Phase 2a: the turtle and reef lines now come from the
        // engine (Ecology.wildlifeCodexLines) so the page and the probe
        // assert on the same strings. The nesting ground is the Far Beach.
        java.util.List<String> codexLines = e.wildlifeCodexLines(sim);
        String turtleLine = codexLines.size() >= 2
                ? codexLines.get(codexLines.size() - 2) : "";
        String reefLine = codexLines.size() >= 1
                ? codexLines.get(codexLines.size() - 1) : "";

        addSection(content, context, "Turtles");
        if (e.turtleSeasons == 0) {
            addBody(content, context, "The turtles have not nested yet. When they do, "
                    + "the camp faces a choice: harvest the eggs now, because the camp is "
                    + "hungry — or protect the nests, and more turtles return next year.");
        } else {
            addBody(content, context, e.turtleSeasons
                    + (e.turtleSeasons == 1 ? " turtle season has" : " turtle seasons have")
                    + " come. The camp harvested " + (int) e.turtleEggsHarvested
                    + " eggs' worth of meals and protected " + e.turtleEggsProtected
                    + " nests, and " + e.turtleReturns + " protected nests will pay back "
                    + "as more turtles next year.");
        }
        if (!turtleLine.isEmpty()) {
            addBody(content, context, turtleLine);
        }

        addSection(content, context, "Reef life");
        if (!reefLine.isEmpty()) {
            addBody(content, context, reefLine);
        }

        addSection(content, context, "Wildlife stocks");
        if (codexLines.size() > 2) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < codexLines.size() - 2; i++) {
                if (i > 0) sb.append("\n");
                sb.append(codexLines.get(i));
            }
            addBody(content, context, sb.toString());
        }

        addSection(content, context, "Beached whale");
        if (e.whalesBeached == 0) {
            addBody(content, context, "No whale has ever beached here. One would be "
                    + "weeks of meat — if the camp can butcher it before it spoils — and "
                    + "its bones become tools.");
        } else if (e.whaleActive) {
            addBody(content, context, "A whale beached, and the camp is butchering it — "
                    + (int) e.whaleMealsLeft + " meals left on the carcass, "
                    + (int) e.whaleMealsButchered + " already cut and stored.");
        } else {
            addBody(content, context, e.whalesBeached
                    + (e.whalesBeached == 1 ? " whale has" : " whales have")
                    + " beached here, and the camp butchered " + (int) e.whaleMealsButchered
                    + " meals from them. The best bones became tools.");
        }

        addSection(content, context, "The wreck and the forest");
        StringBuilder wb = new StringBuilder();
        if (e.wreckReefProgress >= 100) {
            wb.append("The old wreck is a reef now, and the fish shelter in it. ");
        } else if (e.wreckReefProgress > 1) {
            wb.append("The old wreck is becoming a reef — ").append((int) e.wreckReefProgress)
                    .append("% grown, coral and weed over the ruin, fish crowding around it. ");
        } else {
            wb.append("The old wreck is still a wreck. Given years, coral and weed will take it over. ");
        }
        if (e.saplingsRegrown > 0) {
            wb.append(e.saplingsRegrown).append(e.saplingsRegrown == 1 ? " sapling has" : " saplings have")
                    .append(" regrown where the forest was cut.");
        } else {
            wb.append("The forest has not needed to regrow yet.");
        }
        if (e.guanoCompostGiven > 0) {
            wb.append(" Seabird guano has fed the soil — ").append((int) e.guanoCompostGiven)
                    .append(" measures of compost from the colonies on the cliffs.");
        }
        addBody(content, context, wb.toString().trim());
        CodexEntity.allData(nav, content, "All data", sim.ecology);
    }

    /**
     * v1.8.8: Civilization — written laws, shell money, market day,
     * specialists and the school, the common store, feasts and standing,
     * treaties. Mirrors renderEcology's structure: header with key
     * number (laws written), infobox, sections, then the tier-3
     * "All data" safety net on sim.civilization.
     */
    public static void renderCivilization(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Civilization c = sim.civilization;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Laws written", String.valueOf(c.lawsWritten)));
        info.add(row("Market trades", String.valueOf(c.marketTrades)));
        info.add(row("Market days", String.valueOf(c.marketDays)));
        info.add(row("Shells in the camp", String.valueOf(c.totalShells())));
        info.add(row("Shells found", String.valueOf(c.shellsMinted)));
        info.add(row("A meal costs now", c.mealPrice(sim) + " shells"));
        info.add(row("Market stalls", String.valueOf(c.marketSlots())));
        info.add(row("Specialists named", String.valueOf(c.specialistsNamed)));
        info.add(row("Apprentice lessons", String.valueOf(c.apprenticeLessons)));
        info.add(row("Apprenticeships formed", String.valueOf(c.apprenticeshipsFormed)));
        info.add(row("Apprenticeships completed", String.valueOf(c.apprenticeshipsCompleted)));
        info.add(row("School sessions", String.valueOf(c.schoolSessions)));
        info.add(row("School place", c.schoolPlaceName() == null ? "—" : c.schoolPlaceName()));
        info.add(row("Children taught", String.valueOf(c.schoolChildrenTaught)));
        info.add(row("Tribute collected", String.valueOf(c.tributeCollected)));
        info.add(row("Tribute spent", String.valueOf(c.tributeSpent)));
        info.add(row("Festivals held", String.valueOf(c.festivalsHeld)));
        info.add(row("Treaties signed", String.valueOf(c.treatiesSigned)));
        info.add(row("Trials cited by law", String.valueOf(c.trialCitations)));
        info.add(row("Resentment events", String.valueOf(c.resentmentEvents)));
        addHeader(nav, content, sim, "Civilization", "civilization",
                "Laws written", String.valueOf(c.lawsWritten),
                CodexTheme.STAT_HEALTH,
                c.totalShells() + " shell" + (c.totalShells() == 1 ? "" : "s") + " in the camp",
                c.marketTrades + " market trade" + (c.marketTrades == 1 ? "" : "s"),
                c.specialistsNamed + " specialist" + (c.specialistsNamed == 1 ? "" : "s") + " named");
        addInfobox(content, context, info);
        addBody(content, context,
                "Ten castaways stop being a stranded group and start being a camp with rules. "
                        + "Someone writes the first laws down. Shells become money, and once a week the camp "
                        + "holds a market day. The best at each craft are named for it, and the children are "
                        + "taught together. A little of the surplus goes into a common store, and the common "
                        + "store feeds the sick and the old first. On feast days they eat together, and when "
                        + "the far island is in sight they sign treaties with it.");

        addSection(content, context, "Written laws");
        if (c.laws.isEmpty()) {
            addBody(content, context, "No laws written yet. The first laws come when the camp is steady "
                    + "enough to hold a council — drawn from things that really happened: a death, a trial, "
                    + "a trade, a child born.");
        } else {
            LinearLayout laws = CodexWidgets.entryCard(context);
            for (Civilization.Law l : c.laws) {
                Person writer = sim.getPerson(l.writerId);
                StringBuilder line = new StringBuilder("\u2022 ").append(l.name).append(" — ").append(l.text);
                line.append(" [").append(l.trigger).append("]");
                if (writer != null) {
                    line.append(" Written by ").append(writer.firstName)
                            .append(", day ").append(dayOf(l.minute)).append(".");
                }
                addBody(laws, context, line.toString());
            }
            content.addView(laws);
        }

        addSection(content, context, "Shells and market day");
        if (c.totalShells() == 0 && c.marketTrades == 0) {
            addBody(content, context, "No shells found yet, and no market day held. Shells wash up on the "
                    + "beach; once the camp has some, every seventh day is market day — a meal, or a spare "
                    + "tool, for shells, priced by how scarce food is.");
        } else {
            StringBuilder mb = new StringBuilder();
            mb.append("The camp holds ").append(c.totalShells()).append(" shells. ");
            mb.append(c.marketTrades).append(c.marketTrades == 1 ? " trade has" : " trades have")
                    .append(" been made across ").append(c.marketDays)
                    .append(c.marketDays == 1 ? " market day. " : " market days. ");
            mb.append("A meal costs ").append(c.mealPrice(sim)).append(" shells now, and the market has ")
                    .append(c.marketSlots()).append(c.marketSlots() == 1 ? " stall." : " stalls.");
            addBody(content, context, mb.toString());
        }

        addSection(content, context, "Specialists and the school");
        if (c.specialists.isEmpty() && c.schoolSessions == 0) {
            addBody(content, context, "No specialist named yet, and no school held. When someone's skill "
                    + "passes the camp's bar they are named for it — the fisher, the builder — and an "
                    + "apprentice learns faster at their side. The children are taught together by the "
                    + "most skilled adult.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Integer, String> e : c.specialists.entrySet()) {
                Person p = sim.getPerson(e.getKey());
                if (p == null) continue;
                // Titles already carry their article ("the fisher"), so strip it
                // here — "Daniel is the camp's the forager" is ungrammatical.
                String title = e.getValue();
                if (title.startsWith("the ")) title = title.substring(4);
                sb.append(p.firstName).append(" is the camp's ").append(title).append(". ");
            }
            if (c.apprenticeLessons > 0) {
                sb.append(c.apprenticeLessons).append(" apprentice lessons taught. ");
            }
            if (c.schoolSessions > 0) {
                sb.append("The school has met ").append(c.schoolSessions)
                        .append(c.schoolSessions == 1 ? " time, " : " times, ")
                        .append("teaching ").append(c.schoolChildrenTaught)
                        .append(c.schoolChildrenTaught == 1 ? " child." : " children.");
                if (c.schoolPlaceName() != null) {
                    sb.append(" It meets at ").append(c.schoolPlaceName()).append(".");
                }
                Person teacher = sim.getPerson(c.lastSchoolTeacherId);
                if (teacher != null) sb.append(" ").append(teacher.firstName).append(" teaches it.");
            }
            if (c.activeApprenticeships() > 0) {
                for (Civilization.Apprenticeship ap : c.apprenticeships) {
                    if (!ap.active()) continue;
                    Person master = sim.getPerson(ap.masterId);
                    Person learner = sim.getPerson(ap.learnerId);
                    if (master == null || learner == null || ap.skill == null) continue;
                    sb.append(" ").append(learner.firstName).append(" is learning ")
                            .append(ap.skill.name().toLowerCase().replace('_', ' '))
                            .append(" from ").append(master.firstName).append(" as an apprentice.");
                }
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "The common store");
        if (c.tributeCollected == 0) {
            addBody(content, context, "Nothing levied yet. Once a council exists, a little of the camp's "
                    + "surplus food is set aside in a common store — and the common store feeds the sick "
                    + "and the old first. It never stockpiles: a meal levied is a meal someone needy eats.");
        } else {
            addBody(content, context, "The common store has taken in " + c.tributeCollected
                    + " meals and fed out " + c.tributeSpent
                    + " — to the sick and the old first, never stockpiled away from the camp.");
        }

        addSection(content, context, "Feasts and standing");
        StringBuilder fb = new StringBuilder();
        if (c.festivals.isEmpty()) {
            fb.append("No feast held yet. Solstice days and the Landfall anniversary are feast days — "
                    + "song and dance, and a little extra to eat.");
        } else {
            for (Civilization.Festival f : c.festivals) {
                fb.append("\u2022 ").append(f.name).append(" — ").append(f.occasion)
                        .append(", day ").append(dayOf(f.minute)).append(". ");
            }
        }
        if (c.resentmentEvents > 0) {
            fb.append("Standing has chafed ").append(c.resentmentEvents)
                    .append(c.resentmentEvents == 1 ? " time: " : " times: ")
                    .append("someone holding much more than the rest, and the rest noticing.");
        }
        addBody(content, context, fb.toString().trim());

        addSection(content, context, "Treaties");
        if (c.treaties.isEmpty()) {
            addBody(content, context, "No treaty signed yet. Once the far island is in sight — and once "
                    + "strangers start arriving — the camp can sign agreements: trade, shared fishing "
                    + "grounds, no raiding. A trade treaty opens a third market stall.");
        } else {
            StringBuilder tb = new StringBuilder();
            for (Civilization.Treaty t : c.treaties) {
                tb.append("\u2022 ").append(t.kind).append(" treaty with ").append(t.partner)
                        .append(", day ").append(dayOf(t.minute)).append(". ");
            }
            addBody(content, context, tb.toString().trim());
        }
        CodexEntity.allData(nav, content, "All data", sim.civilization);
    }

    /**
     * v1.9.0: Sacred objects — things the camp keeps as sacred: found
     * and made, kept in a sacred place by one keeper, sometimes lost,
     * sometimes fought over, and passed on when the keeper dies.
     * Mirrors renderCivilization's structure: header with key number
     * (objects kept), infobox, sections, then the tier-3 "All data"
     * safety net on sim.sacredObjects.
     */
    public static void renderSacredObjects(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        SacredObjects s = sim.sacredObjects;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Objects kept", String.valueOf(s.objects.size())));
        info.add(row("Objects found", String.valueOf(s.objectsFound)));
        info.add(row("Objects made", String.valueOf(s.objectsMade)));
        info.add(row("Objects lost", String.valueOf(s.objectsLost)));
        info.add(row("Custody disputes", String.valueOf(s.disputes)));
        info.add(row("Inheritances", String.valueOf(s.inheritances)));
        info.add(row("Times tended", String.valueOf(s.tendings)));
        String firstKeeper = "";
        if (!s.objects.isEmpty()) {
            Person k = sim.getPerson(s.objects.get(0).keeperId);
            if (k != null) firstKeeper = k.firstName + " keeps " + s.objects.get(0).name;
        }
        addHeader(nav, content, sim, "Sacred objects", "sacred",
                "Objects kept", String.valueOf(s.objects.size()),
                CodexTheme.STAT_HEALTH,
                firstKeeper,
                s.objectsLost + " object" + (s.objectsLost == 1 ? "" : "s") + " lost",
                s.disputes + " custody dispute" + (s.disputes == 1 ? "" : "s"));
        addInfobox(content, context, info);
        addBody(content, context,
                "Some things on the island are not used. They are kept. A carving the sea washed up, "
                        + "a smooth black stone, a compass that does not work, a child's shoe, a rusted key — "
                        + "or something someone made: a carved marker, a woven cord. Each one lives in a sacred "
                        + "place, in one person's keeping, and it means something to the camp. It gives nobody "
                        + "any power and makes nothing easier. It is only kept, and thought about, and — when "
                        + "two people want to keep the same one — fought over. When a keeper dies, it passes on.");

        addSection(content, context, "Objects kept");
        if (s.objects.isEmpty()) {
            addBody(content, context, "Nothing kept as sacred yet. Things wash up on the beach, and sometimes "
                    + "someone makes something worth keeping — a carving, a cord — and the camp starts keeping it.");
        } else {
            LinearLayout kept = CodexWidgets.entryCard(context);
            for (SacredObjects.SacredObject o : s.objects) {
                Person keeper = sim.getPerson(o.keeperId);
                StringBuilder line = new StringBuilder("\u2022 ").append(o.name).append(" — ").append(o.meaning).append(".");
                if (keeper != null) line.append(" Kept by ").append(keeper.firstName);
                line.append(", in ").append(o.place).append(", since day ").append(dayOf(o.foundMinute)).append(".");
                addBody(kept, context, line.toString());
            }
            content.addView(kept);
        }

        addSection(content, context, "Objects lost");
        if (s.lostObjects.isEmpty()) {
            addBody(content, context, "Nothing lost yet. Sacred things can be washed away by a high tide, or "
                    + "misplaced, or left without a keeper when no one remains to take them up.");
        } else {
            LinearLayout lost = CodexWidgets.entryCard(context);
            for (SacredObjects.SacredObject o : s.lostObjects) {
                addBody(lost, context, "\u2022 " + o.name + " — lost, day " + dayOf(o.lostMinute)
                        + " (" + o.lostReason + "). " + o.meaning + ".");
            }
            content.addView(lost);
        }

        addSection(content, context, "Custody and inheritance");
        StringBuilder cb = new StringBuilder();
        if (s.disputes == 0 && s.inheritances == 0) {
            cb.append("No custody dispute yet, and no object passed on yet. When two people want to keep the same "
                    + "object, the camp sits in judgement on it, the way it settles things. When a keeper dies, "
                    + "the object passes to the keeper's child, or to the one who held the keeper dearest.");
        } else {
            if (s.disputes > 0) {
                cb.append(s.disputes).append(s.disputes == 1 ? " custody dispute. " : " custody disputes. ");
                if (!s.lastDisputeObjectName.isEmpty()) {
                    cb.append("The last was over ").append(s.lastDisputeObjectName).append(". ");
                }
            }
            if (s.inheritances > 0) {
                cb.append(s.inheritances).append(s.inheritances == 1 ? " object has" : " objects have")
                        .append(" passed to a new keeper. ");
            }
            if (s.tendings > 0) {
                cb.append("Keepers have tended their objects ").append(s.tendings)
                        .append(s.tendings == 1 ? " time." : " times.");
            }
        }
        addBody(content, context, cb.toString().trim());
        CodexEntity.allData(nav, content, "All data", sim.sacredObjects);
    }

    /**
     * v1.9.0: The new people — the last founder, the founders gone,
     * the colony's own name, island-born coming of age, ancestors.
     * Mirrors renderCivilization's structure: header with key
     * number (founders alive), infobox, sections, then the tier-3
     * "All data" safety net on sim.newPeople.
     */
    public static void renderNewPeople(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        NewPeople np = sim.newPeople;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Founders alive", String.valueOf(np.foundersAlive)));
        info.add(row("Last founder", np.lastFounderId >= 0 && sim.getPerson(np.lastFounderId) != null
                ? sim.getPerson(np.lastFounderId).firstName : "—"));
        info.add(row("Founders gone", np.foundersGone ? "Day " + dayOf(np.foundersGoneMinute) : "—"));
        info.add(row("Colony name", np.colonyName.isEmpty() ? "Not named yet" : np.colonyName));
        info.add(row("Named by", np.colonyNameGiverId >= 0 && sim.getPerson(np.colonyNameGiverId) != null
                ? sim.getPerson(np.colonyNameGiverId).firstName : "—"));
        info.add(row("Ancestors named", String.valueOf(np.ancestors.size())));
        info.add(row("Island-born come of age", String.valueOf(np.comingOfAgeEvents)));
        info.add(row("Reflections", String.valueOf(np.reflectionEvents)));
        addHeader(nav, content, sim, "The new people", "newpeople",
                "Founders alive", String.valueOf(np.foundersAlive),
                CodexTheme.STAT_HEALTH,
                np.colonyName.isEmpty() ? "No colony name yet" : "The colony is " + np.colonyName,
                np.comingOfAgeEvents + " island-born come of age",
                np.ancestors.size() + " ancestor" + (np.ancestors.size() == 1 ? "" : "s") + " named");
        addInfobox(content, context, info);
        addBody(content, context,
                "Ten people woke on the beach. One by one the founders go, and the people born "
                        + "on the island become the people. When only one founder is left, the camp "
                        + "knows it. When the last one goes, the dead founders become ancestors, "
                        + "their names spoken of in stories — and the colony gives itself a name of "
                        + "its own. The island-born come of age at eighteen, and from then on they "
                        + "are the new people.");

        addSection(content, context, "The founders");
        if (np.foundersAlive == 10) {
            addBody(content, context, "All ten founders are still alive.");
        } else if (np.foundersAlive == 1 && np.lastFounderId >= 0) {
            Person last = sim.getPerson(np.lastFounderId);
            addBody(content, context, (last == null ? "One founder" : last.firstName)
                    + " is the last founder left alive, noted on day "
                    + dayOf(np.lastFounderMinute) + ".");
        } else if (np.foundersGone) {
            addBody(content, context, "The founders are gone — the last of them went on day "
                    + dayOf(np.foundersGoneMinute) + ".");
        } else {
            addBody(content, context, np.foundersAlive + " of the ten founders are still alive.");
        }

        addSection(content, context, "The colony's name");
        if (np.colonyName.isEmpty()) {
            addBody(content, context, "The colony has not named itself yet. It names itself "
                    + "when the founders are gone, in the words of the island-born.");
        } else {
            Person giver = sim.getPerson(np.colonyNameGiverId);
            addBody(content, context, "The colony calls itself " + np.colonyName
                    + (giver == null ? "." : ", named by " + giver.firstName
                            + " on day " + dayOf(np.colonyNameMinute) + "."));
        }

        addSection(content, context, "The island-born");
        if (np.comingOfAgeIds.isEmpty()) {
            addBody(content, context, "No island-born person has come of age yet. Children born "
                    + "on the island come of age at eighteen, and are marked as the new people.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (int id : np.comingOfAgeIds) {
                Person p = sim.getPerson(id);
                if (p == null) continue;
                sb.append("\u2022 ").append(p.firstName).append(" came of age on day ")
                        .append(dayOf(np.comingOfAgeMinutes.getOrDefault(id, 0L))).append(". ");
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "Ancestors");
        if (np.ancestors.isEmpty()) {
            addBody(content, context, "No founder has died yet, so no founder is an ancestor. "
                    + "The dead founders are named as ancestors when the founders are gone.");
        } else {
            StringBuilder sb = new StringBuilder("The dead founders are ancestors now, and their names "
                    + "are spoken of in stories: ");
            for (int i = 0; i < np.ancestors.size(); i++) {
                if (i > 0) sb.append(i == np.ancestors.size() - 1 ? ", and " : ", ");
                sb.append(np.ancestors.get(i));
            }
            sb.append(".");
            if (!np.departedFounders.isEmpty()) {
                sb.append(" ");
                for (int i = 0; i < np.departedFounders.size(); i++) {
                    if (i > 0) sb.append(i == np.departedFounders.size() - 1 ? " and " : ", ");
                    sb.append(np.departedFounders.get(i));
                }
                sb.append(" sailed away, fate unknown.");
            }
            addBody(content, context, sb.toString());
        }
        CodexEntity.allData(nav, content, "All data", sim.newPeople);
    }

    /**
     * v1.9.0: War and the shadow — disputes in the camp, trials under
     * the laws, tribute resented, inequality enforced, and raiders
     * from the sea. Mirrors renderCivilization's structure: header
     * with key number (open disputes), infobox, sections, then the
     * tier-3 "All data" safety net on sim.warShadow.
     */
    public static void renderWarShadow(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        WarShadow w = sim.warShadow;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Open disputes", String.valueOf(w.disputes.size())));
        info.add(row("Disputes opened", String.valueOf(w.disputesOpened)));
        info.add(row("Quarrels gone to trial", String.valueOf(w.disputesResolvedTrial)));
        info.add(row("Quarrels mended", String.valueOf(w.disputesReconciled)));
        info.add(row("Quarrels faded", String.valueOf(w.disputesFaded)));
        info.add(row("Feuds lingering", String.valueOf(w.feudsLingering)));
        info.add(row("Tribute grudges", String.valueOf(w.tributeGrudges)));
        info.add(row("Inequality enforced", String.valueOf(w.enforcements)));
        info.add(row("Raids sighted", String.valueOf(w.raidsSighted)));
        info.add(row("Raids landed", String.valueOf(w.raidsLanded)));
        info.add(row("Raids driven off", String.valueOf(w.raidsDrivenOff)));
        info.add(row("Raids bought off", String.valueOf(w.raidsBoughtOff)));
        info.add(row("Raids hidden from", String.valueOf(w.raidsHidden)));
        info.add(row("Killed in raids", String.valueOf(w.raidDeaths)));
        info.add(row("Hurt in raids", String.valueOf(w.raidInjuries)));
        info.add(row("Salvage taken by raiders", String.valueOf(w.raidSalvageTaken)));
        addHeader(nav, content, sim, "War and the shadow", "war",
                "Open disputes", String.valueOf(w.disputes.size()),
                CodexTheme.STAT_HEALTH,
                w.raidsLanded + " raid" + (w.raidsLanded == 1 ? "" : "s") + " came ashore",
                w.disputesResolvedTrial + " quarrel" + (w.disputesResolvedTrial == 1 ? "" : "s") + " went to trial",
                w.raidDeaths + " killed in raids");
        addInfobox(content, context, info);
        addBody(content, context,
                "Laws and shells and a common store made the camp a camp — and gave it "
                        + "a shadow. People fall out over food and shares, over shells, over "
                        + "the tribute itself, and a quarrel left alone can end at the council, "
                        + "in a trial under the laws. And the sea brings worse than traders: "
                        + "a strange boat, seen days before it lands, full of people who want "
                        + "what the camp has. The camp hides, or pays, or drives them off "
                        + "with fire and noise.");

        addSection(content, context, "Disputes in the camp");
        if (w.disputes.isEmpty() && w.disputesOpened == 0) {
            addBody(content, context, "No quarrel yet. When two people fall out — over food, "
                    + "work, shells, the tribute, a tool, or words — the dispute heats up "
                    + "day by day, until it goes to a trial or the two make it up.");
        } else {
            StringBuilder db = new StringBuilder();
            for (WarShadow.Dispute d : w.disputes) {
                Person a = sim.getPerson(d.aId);
                Person b = sim.getPerson(d.bId);
                db.append("\u2022 ").append(a == null ? "Someone" : a.firstName)
                        .append(" and ").append(b == null ? "someone" : b.firstName)
                        .append(", over ").append(WarShadow.issueWords(d.issue))
                        .append(", day ").append(dayOf(d.openedMinute)).append(". ");
            }
            db.append(w.disputesResolvedTrial).append(" quarrel")
                    .append(w.disputesResolvedTrial == 1 ? " went" : "s went")
                    .append(" to trial, ").append(w.disputesReconciled).append(" mended, ")
                    .append(w.disputesFaded).append(" faded away.");
            if (w.feudsLingering > 0) {
                db.append(" ").append(w.feudsLingering).append(" feud")
                        .append(w.feudsLingering == 1 ? " still lingers." : "s still linger.");
            }
            addBody(content, context, db.toString().trim());
        }

        addSection(content, context, "The tribute, resented");
        if (w.tributeGrudges == 0 && w.enforcements == 0) {
            addBody(content, context, "The common store feeds the sick first — but the levy "
                    + "is felt, and when one person holds far more than the rest, the gap "
                    + "itself becomes a quarrel. Nothing here yet.");
        } else {
            addBody(content, context, "The tribute has been resented " + w.tributeGrudges
                    + (w.tributeGrudges == 1 ? " time" : " times")
                    + ", and the one who holds most has asserted the first share "
                    + w.enforcements + (w.enforcements == 1 ? " time." : " times."));
        }

        addSection(content, context, "Raiders from the sea");
        if (w.raidsSighted == 0) {
            addBody(content, context, "No strange boat seen yet. When one is sighted the camp "
                    + "has days of warning before it lands — time to hide, to count shells "
                    + "for tribute, or to stand by the fire with spears in hand.");
        } else {
            StringBuilder rb = new StringBuilder();
            rb.append(w.raidsSighted).append(" strange boat")
                    .append(w.raidsSighted == 1 ? " sighted, " : "s sighted, ")
                    .append(w.raidsLanded).append(w.raidsLanded == 1 ? " raid landed: " : " raids landed: ")
                    .append(w.raidsDrivenOff).append(" driven off, ")
                    .append(w.raidsBoughtOff).append(" bought off with shells, ")
                    .append(w.raidsHidden).append(" hidden from. ");
            if (w.raidDeaths > 0) {
                rb.append(w.raidDeaths).append(w.raidDeaths == 1 ? " person was" : " people were")
                        .append(" killed in raids. ");
            }
            if (w.raidInjuries > 0) {
                rb.append(w.raidInjuries).append(w.raidInjuries == 1 ? " person was" : " people were")
                        .append(" hurt. ");
            }
            if (w.raidSalvageTaken > 0) {
                rb.append("The raiders took ").append(w.raidSalvageTaken)
                        .append(" meals of salvage from the beach.");
            }
            if ("sighted".equals(w.raidState)) {
                rb.append(" A strange boat has been seen — the raiders may land soon.");
            }
            addBody(content, context, rb.toString().trim());
        }
        CodexEntity.allData(nav, content, "All data", sim.warShadow);
    }

    /**
     * v1.9.0: Sea's depths and sky's script — the deep sea (whale spouts,
     * something large below the boats, deep wrecks and the dives into
     * them, strange catches) and the sky as a written record (aurorae,
     * strange stars, eclipses as the colony interpreted them). Mirrors
     * renderCivilization's structure: header with key number (wrecks
     * sighted), infobox, sections, then the tier-3 "All data" safety
     * net on sim.seaSky. Comets are SkyTime's and are only read here.
     */
    public static void renderSeaSky(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        SeaSky s = sim.seaSky;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Whale spouts seen", String.valueOf(s.whaleSpouts)));
        info.add(row("Deep shapes seen", String.valueOf(s.deepShapes)));
        info.add(row("Wrecks sighted", String.valueOf(s.wrecksSighted)));
        info.add(row("Wreck dives", String.valueOf(s.dives)));
        info.add(row("Dive injuries", String.valueOf(s.diveInjuries)));
        info.add(row("Relics brought up", String.valueOf(s.relicsFound)));
        info.add(row("Strange catches", String.valueOf(s.strangeCatchCount)));
        info.add(row("Aurorae seen", String.valueOf(s.aurorae)));
        info.add(row("Strange stars seen", String.valueOf(s.starsSeen)));
        info.add(row("Eclipses interpreted", String.valueOf(s.eclipsesInterpreted)));
        addHeader(nav, content, sim, "The deep sea and the sky", "sea-sky",
                "Wrecks sighted", String.valueOf(s.wrecksSighted),
                CodexTheme.STAT_WATER,
                s.whaleSpouts + " whale spout" + (s.whaleSpouts == 1 ? "" : "s") + " seen far out",
                s.starsSeen + " strange star" + (s.starsSeen == 1 ? "" : "s") + " seen",
                s.eclipsesInterpreted + " eclipse" + (s.eclipsesInterpreted == 1 ? "" : "s") + " written down");
        addInfobox(content, context, info);
        addBody(content, context,
                "Beyond the reef the sea is deep, and the camp watches it without owning it. "
                        + "A whale blows far out. Something large slides under the fishing boats and is "
                        + "never seen whole. A wreck lies in deep water, and sometimes someone dives to it, "
                        + "at risk, and comes back with a keepsake — never food, never a tool. Overhead, "
                        + "the sky is the camp's history book: new stars that stay for weeks, lights nobody "
                        + "can name, and eclipses the camp writes down with its own reading of what they meant.");

        addSection(content, context, "The deep sea");
        if (s.whaleSpouts == 0 && s.deepShapes == 0 && s.wrecks.isEmpty()) {
            addBody(content, context, "Nothing seen in the deep yet. The camp fishes the shallows and "
                    + "watches the horizon; sooner or later a whale blows far out, or a shadow passes "
                    + "under the boats, or a wreck shows in the clear water beyond the reef.");
        } else {
            StringBuilder sb = new StringBuilder();
            if (s.whaleSpouts > 0) {
                sb.append("A whale's spout has been seen far out ").append(s.whaleSpouts)
                        .append(s.whaleSpouts == 1 ? " time. " : " times. ");
            }
            if (s.deepShapes > 0) {
                sb.append("Something large has moved below the boats ").append(s.deepShapes)
                        .append(s.deepShapes == 1 ? " time " : " times ")
                        .append("— a shadow longer than a boat, never surfacing, never seen whole. ");
            }
            if (!s.wrecks.isEmpty()) {
                for (SeaSky.Wreck w : s.wrecks) {
                    sb.append("\u2022 A wreck in ").append(w.depthFathoms).append(" fathoms, day ")
                            .append(w.day + 1).append(": ").append(w.kind).append(". ");
                    if (w.dived) {
                        Person diver = sim.getPerson(w.diverId);
                        sb.append(diver == null ? "Someone dived it" : diver.firstName + " dived it");
                        if (w.injured) sb.append(" and came up hurt");
                        if (w.relic != null && !w.relic.isEmpty()) sb.append(", bringing up ").append(w.relic);
                        sb.append(". ");
                    } else {
                        sb.append("Left alone. ");
                    }
                }
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "Relics from the deep");
        if (s.relics.isEmpty()) {
            addBody(content, context, "Nothing brought up yet. A dive that goes well brings back only a "
                    + "keepsake — a bell, a compass, a carved figurehead — a thing from another ship, "
                    + "kept by the fire. It is worth nothing the camp can eat.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (SeaSky.Relic r : s.relics) {
                Person diver = sim.getPerson(r.diverId);
                sb.append("\u2022 ").append(r.name);
                if (diver != null) sb.append(", brought up by ").append(diver.firstName);
                sb.append(", day ").append(r.day + 1).append(". ");
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "Strange catches");
        if (s.strangeCatches.isEmpty()) {
            addBody(content, context, "Nothing strange come up in the lines yet. Sooner or later a fisher "
                    + "brings in something odd — a two-tailed fish, a deep fish pale as milk, a sealed "
                    + "bottle. It is looked at, talked about, and thrown back. It is never eaten.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (SeaSky.StrangeCatch c : s.strangeCatches) {
                Person finder = sim.getPerson(c.finderId);
                sb.append("\u2022 ").append(c.kind);
                if (finder != null) sb.append(", brought in by ").append(finder.firstName);
                sb.append(", day ").append(c.day + 1).append(". ");
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "The sky as a record");
        if (s.aurorae == 0 && s.stars.isEmpty() && s.eclipseNotes.isEmpty()) {
            addBody(content, context, "Nothing written in the sky yet. On dark-moon nights the northern "
                    + "sky can burn green. A new star may appear and stay for weeks. And when the moon "
                    + "or the sun eclipses, the camp writes down what it meant — the eclipse is part of "
                    + "their history now.");
        } else {
            StringBuilder sb = new StringBuilder();
            if (s.aurorae > 0) {
                sb.append("Aurorae seen: ").append(s.aurorae)
                        .append(". Green light over the northern sea, on dark-moon nights. ");
            }
            if (!s.stars.isEmpty()) {
                for (SeaSky.StarRecord star : s.stars) {
                    sb.append("\u2022 ").append(star.name).append(", appeared day ")
                            .append(star.startDay + 1).append(", stayed ")
                            .append(star.nightsSeen).append(star.nightsSeen == 1 ? " night. " : " nights. ");
                }
                if (s.starVisible) sb.append(s.starName).append(" is still in the sky. ");
            }
            if (sim.skyTime != null && sim.skyTime.cometVisible) {
                sb.append("A comet, ").append(sim.skyTime.cometName)
                        .append(", hangs in the sky now. ");
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "Eclipses, as the colony wrote them");
        if (s.eclipseNotes.isEmpty()) {
            addBody(content, context, "No eclipse interpreted yet. When the moon or the sun eclipses, "
                    + "the camp writes the day in the chronicle with its own reading of what the "
                    + "eclipse meant — an omen, a warning, the sky doing what it wants.");
        } else {
            LinearLayout notes = CodexWidgets.entryCard(context);
            for (SeaSky.EclipseNote n : s.eclipseNotes) {
                addBody(notes, context, "\u2022 " + n.kind + " eclipse, day " + (n.day + 1) + ": "
                        + n.interpretation);
            }
            content.addView(notes);
        }
        CodexEntity.allData(nav, content, "All data", sim.seaSky);
    }

    /**
     * v1.9.0: The invisible world — disease vectors, spirits, microbes,
     * the unseen. Mirrors renderCivilization's structure: header with key
     * number (theories formed), infobox, sections, then the tier-3
     * "All data" safety net on sim.invisibleWorld. A theory's rightness
     * is shown only once judged: untested theories say "Not yet judged"
     * (the camp does not know yet), confirmed ones say so, discarded
     * ones have already left the record.
     */
    public static void renderInvisibleWorld(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        InvisibleWorld w = sim.invisibleWorld;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Theories formed", String.valueOf(w.theoriesFormed)));
        info.add(row("Theories confirmed", String.valueOf(w.theoriesConfirmed)));
        info.add(row("Theories discarded", String.valueOf(w.theoriesDiscarded)));
        info.add(row("Water sources known tainted", String.valueOf(w.taintedDiscovered)));
        info.add(row("Things learned", String.valueOf(w.practicesLearned)));
        info.add(row("Spirits blamed", String.valueOf(w.spiritBlames)));
        info.add(row("Light fevers", String.valueOf(w.mildFevers)));
        addHeader(nav, content, sim, "The invisible world", "invisible",
                "Theories formed", String.valueOf(w.theoriesFormed),
                CodexTheme.STAT_HEALTH,
                w.taintedDiscovered + " water source" + (w.taintedDiscovered == 1 ? "" : "s") + " known tainted",
                w.practicesLearned + " thing" + (w.practicesLearned == 1 ? "" : "s") + " learned",
                w.spiritBlames + " spirit blame" + (w.spiritBlames == 1 ? "" : "s"));
        addInfobox(content, context, info);
        addBody(content, context,
                "They cannot see what makes them sick, and so they guess — and then they test the guess. "
                        + "The biting flies, the standing water, the grave ground: each illness is a clue, and each "
                        + "clue becomes a theory the camp holds, argues over, and judges by watching what happens next. "
                        + "Some theories are right. Some are wrong, and the camp says so. What survives the watching "
                        + "becomes knowledge: wash hands after the sick, boil the water, keep food covered from the flies.");

        addSection(content, context, "Theories about the unseen");
        if (w.theories.isEmpty()) {
            addBody(content, context, "No theory held yet. When someone falls ill, the camp reaches for a cause "
                    + "it can name — the flies, the water, the night air, a spirit in the dark — and then watches "
                    + "to see if the pattern holds.");
        } else {
            LinearLayout theories = CodexWidgets.entryCard(context);
            for (InvisibleWorld.Theory t : w.theories) {
                Person believer = sim.getPerson(t.believerId);
                StringBuilder line = new StringBuilder("\u2022 ").append(t.vector);
                if (believer != null) line.append(" — believed by ").append(believer.firstName);
                line.append(", day ").append(dayOf(t.minute)).append(". ");
                if (t.confirmed) line.append("Confirmed: the pattern held.");
                else line.append("Not yet judged.");
                addBody(theories, context, line.toString());
            }
            content.addView(theories);
        }

        addSection(content, context, "Tainted water");
        if (w.taintedSources.isEmpty()) {
            addBody(content, context, "No water source known tainted yet. Two people falling ill after drinking "
                    + "from the same place is what names it — the spring has never been blamed, and never should be.");
        } else {
            StringBuilder tb = new StringBuilder();
            for (InvisibleWorld.TaintedSource t : w.taintedSources) {
                Person d = sim.getPerson(t.discovererId);
                tb.append("\u2022 ").append(t.source).append(" — named tainted, day ").append(dayOf(t.minute));
                if (d != null) tb.append(", found by ").append(d.firstName);
                tb.append(". ");
            }
            addBody(content, context, tb.toString().trim());
        }

        addSection(content, context, "What the camp has learned");
        if (w.practices.isEmpty()) {
            addBody(content, context, "Nothing learned yet. Washing hands after the sick, boiling the drinking "
                    + "water, covering food from the flies, keeping the sick apart at night — these are learned "
                    + "the slow way, by watching what keeps people well.");
        } else {
            LinearLayout learned = CodexWidgets.entryCard(context);
            for (InvisibleWorld.Practice p : w.practices) {
                Person learner = sim.getPerson(p.learnerId);
                StringBuilder line = new StringBuilder("\u2022 ").append(p.name).append(" — ").append(p.text);
                if (learner != null) line.append(" Learned by ").append(learner.firstName);
                line.append(", day ").append(dayOf(p.minute)).append(".");
                if (p.followers > 0) {
                    line.append(" ").append(p.followers).append(p.followers == 1 ? " other follows it." : " others follow it.");
                }
                addBody(learned, context, line.toString());
            }
            content.addView(learned);
        }

        addSection(content, context, "Spirits blamed");
        if (w.spiritBlames == 0) {
            addBody(content, context, "No spirit blamed yet. When an illness has no cause anyone can name, "
                    + "someone blames something unseen in the dark — and the camp does not know yet that they are wrong.");
        } else {
            addBody(content, context, "Spirits have been blamed " + w.spiritBlames
                    + (w.spiritBlames == 1 ? " time. " : " times. ")
                    + "A spirit is blamed for what nothing else explains — and a spirit has never once been the cause.");
        }

        addSection(content, context, "Light fevers");
        if (w.mildFevers == 0) {
            addBody(content, context, "No light fever yet. When the unseen is in play, someone comes down with a "
                    + "light fever now and then — warm, aching, and gone in a day or two. It has never killed anyone.");
        } else {
            addBody(content, context, w.mildFevers + (w.mildFevers == 1 ? " light fever" : " light fevers")
                    + " so far — each one mild, each one passing on its own in a day or two.");
        }
        CodexEntity.allData(nav, content, "All data", sim.invisibleWorld);
    }

    /**
     * v1.9.0: The archive — the law tablets, the chronicle, the maps.
     * Each a physical thing with a place, a keeper, and a copy count;
     * a lost record shows its fading flag and its remnant, never its
     * old contents. Mirrors renderCivilization's structure: header
     * with key number (copies held), infobox, sections, then the
     * tier-3 "All data" safety net on sim.archive.
     */
    public static void renderArchive(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Archive a = sim.archive;
        int copiesHeld = 0;
        for (Archive.Record r : a.records) copiesHeld += r.copies;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Records held", String.valueOf(a.recordsCreated)));
        info.add(row("Copies held now", String.valueOf(copiesHeld)));
        info.add(row("Copies made", String.valueOf(a.copiesMade)));
        info.add(row("Copies lost", String.valueOf(a.copiesLost)));
        info.add(row("Lost to fire", String.valueOf(a.copiesLostToFire)));
        info.add(row("Burned deliberately", String.valueOf(a.copiesBurned)));
        info.add(row("Disputes over records", String.valueOf(a.disputes)));
        info.add(row("Copyist's errors", String.valueOf(a.variantErrors)));
        info.add(row("Rewrites from memory", String.valueOf(a.rewritesFromMemory)));
        addHeader(nav, content, sim, "The archive", "archive",
                "Copies held", String.valueOf(copiesHeld),
                CodexTheme.STAT_HEALTH,
                a.copiesLost + " cop" + (a.copiesLost == 1 ? "y" : "ies") + " lost",
                a.copiesBurned + " burned",
                a.recordsCreated + " record" + (a.recordsCreated == 1 ? "" : "s") + " kept");
        addInfobox(content, context, info);
        addBody(content, context,
                "The camp's memory has a body. The law tablets stand propped by the fire, the chronicle "
                        + "is kept in the largest shelter, the maps are rolled in bark in the keeper's shelter. "
                        + "A scribe copies them by hand — the school's teacher, when the school has met — and "
                        + "copies can disagree: a copyist's slip becomes a variant line, and a variant can be "
                        + "disputed, and a disputed copy can be burned. Fire takes copies too. When the last "
                        + "copy of a record is gone, what it said is gone with it, and only what the camp still "
                        + "remembers is left. Losing a copy never touches the live log or the save — the archive "
                        + "tracks copies, not the events themselves. The laws themselves live on the Civilization page.");
        if (a.records.isEmpty()) {
            addBody(content, context, "No records kept yet. The first record comes when the camp writes its "
                    + "first laws, or when the old log entries are folded into the chronicle, or when the "
                    + "wreck's story is found.");
        }
        for (Archive.Record r : a.records) {
            addSection(content, context, r.title.substring(0, 1).toUpperCase() + r.title.substring(1));
            StringBuilder sb = new StringBuilder();
            sb.append("Kept ").append(r.location).append(". ");
            Person keeper = sim.getPerson(r.keeperId);
            if (keeper != null) sb.append(keeper.firstName).append(" keeps it. ");
            if (r.lost) {
                sb.append(a.lostSummary(r.kind));
            } else {
                sb.append(r.copies).append(r.copies == 1 ? " copy held. " : " copies held. ");
                if (!r.contents.isEmpty()) {
                    sb.append("It holds: ");
                    for (String c : r.contents) sb.append("\u2022 ").append(c).append(" ");
                }
            }
            if (!r.variants.isEmpty()) {
                sb.append("The copies disagree in ").append(r.variants.size())
                        .append(r.variants.size() == 1 ? " place: " : " places: ");
                for (String v : r.variants) sb.append(v).append(" ");
            }
            addBody(content, context, sb.toString().trim());
        }
        CodexEntity.allData(nav, content, "All data", sim.archive);
    }

    /**
     * v1.9.0: The world moving on — mainland news heard as hearsay,
     * passing ships that never stop, and the island itself aging.
     * Mirrors renderCivilization's structure: header with key number
     * (news fragments heard), infobox, sections, then the tier-3
     * "All data" safety net on sim.worldMovingOn.
     */
    public static void renderWorldMovingOn(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        WorldMovingOn w = sim.worldMovingOn;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("News fragments heard", String.valueOf(w.newsFragments)));
        info.add(row("War news", String.valueOf(w.warNews)));
        info.add(row("Recovery news", String.valueOf(w.recoveryNews)));
        info.add(row("Smoke on the horizon", String.valueOf(w.smokeSightings)));
        info.add(row("Ships passed without stopping", String.valueOf(w.passingShips)));
        info.add(row("Ships unanswered", String.valueOf(w.shipsUnanswered)));
        info.add(row("Shore changes recorded", String.valueOf(w.shoreChangesCount)));
        info.add(row("Cliff falls recorded", String.valueOf(w.cliffFallsRecorded)));
        info.add(row("Named places overgrown", String.valueOf(w.placesOvergrown)));
        info.add(row("Named places swallowed", String.valueOf(w.placesSwallowed)));
        info.add(row("Beach width now", Units.feet(sim.erosion.beachWidthMetres)));
        info.add(row("Trees standing", String.valueOf(sim.forest.treeCount())));
        addHeader(nav, content, sim, "The world moving on", "world-moving-on",
                "News fragments", String.valueOf(w.newsFragments),
                CodexTheme.STAT_HEALTH,
                w.passingShips + " ship" + (w.passingShips == 1 ? "" : "s") + " passed",
                w.shoreChangesCount + " shore change" + (w.shoreChangesCount == 1 ? "" : "s"),
                w.placesLost() + " place" + (w.placesLost() == 1 ? "" : "s") + " lost");
        addInfobox(content, context, info);
        addBody(content, context,
                "The island is not the whole world, and the world does not wait for the camp. "
                        + "News reaches the island in fragments — a trader's tale, a newspaper "
                        + "fragment fished out of the sea, smoke on the horizon that is not theirs — "
                        + "and every fragment is hearsay, never a full reliable picture. Ships pass "
                        + "far off and never stop. And the island itself ages: the shore changes "
                        + "shape, the beach grows and shrinks, and the forest slowly swallows the "
                        + "places the camp named.");

        addSection(content, context, "News from the mainland — all hearsay");
        if (w.news.isEmpty()) {
            addBody(content, context, "No news from the mainland yet. When it comes it will come "
                    + "as fragments — a trader's tale, a floating newspaper, smoke on the horizon — "
                    + "and nobody here will be able to know how much of it is true.");
        } else {
            LinearLayout news = CodexWidgets.entryCard(context);
            for (WorldMovingOn.NewsFragment f : w.news) {
                addBody(news, context, "\u2022 [" + f.kind + " — " + f.source + ", day "
                        + dayOf(f.minute) + "] " + f.text);
            }
            content.addView(news);
        }

        addSection(content, context, "Ships that passed without stopping");
        if (w.ships.isEmpty()) {
            addBody(content, context, "No ship has passed close enough to see yet. When one does, "
                    + "the camp will wave — and the ship will sail on. Passing ships never rescue "
                    + "anyone; rescue needs a signal, and the signal is another matter.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (WorldMovingOn.PassingShip s : w.ships) {
                Person watcher = sim.getPerson(s.watcherId);
                sb.append("\u2022 A ").append(s.kind).append(", day ").append(dayOf(s.minute));
                if (watcher != null) sb.append(", seen by ").append(watcher.firstName);
                sb.append(" — ").append(s.response).append(". ");
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "The shore, changing");
        addBody(content, context, w.shoreSummary(sim));
        if (w.shoreChanges.isEmpty()) {
            addBody(content, context, "No shore change recorded yet. The beach is still the beach "
                    + "they landed on — for now.");
        } else {
            LinearLayout shore = CodexWidgets.entryCard(context);
            for (WorldMovingOn.ShoreChange c : w.shoreChanges) {
                addBody(shore, context, "\u2022 [" + c.kind + ", day " + dayOf(c.minute) + "] " + c.text);
            }
            content.addView(shore);
        }

        addSection(content, context, "Named places, and what became of them");
        {
            StringBuilder sb = new StringBuilder();
            for (WorldMovingOn.LostPlace p : w.places) {
                sb.append("\u2022 ").append(p.name).append(" — ").append(p.status);
                if (p.changedMinute >= 0) sb.append(", day ").append(dayOf(p.changedMinute));
                sb.append(". ");
            }
            addBody(content, context, sb.toString().trim());
        }
        CodexEntity.allData(nav, content, "All data", sim.worldMovingOn);
    }


    /**
     * v1.9.1 L1: Food preserving — smoking, caching, and the stores
     * that last through lean seasons. Mirrors renderCivilization's
     * structure: header with key number (preserved meals in store),
     * infobox, sections, then the tier-3 "All data" safety net on
     * sim.foodPreserving.
     */
    public static void renderFoodPreserving(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        FoodPreserving f = sim.foodPreserving;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Preserved meals in store", String.valueOf((int) FoodPreserving.preservedMeals(sim))));
        info.add(row("Smoked meals in store", String.valueOf((int) FoodPreserving.smokedMeals(sim))));
        info.add(row("Cached meals in store", String.valueOf((int) FoodPreserving.cachedMeals(sim))));
        info.add(row("Meals smoked, all time", String.valueOf(f.mealsSmoked)));
        info.add(row("Meals cached, all time", String.valueOf(f.mealsCached)));
        info.add(row("Cache raids", String.valueOf(f.cachesRaided)));
        info.add(row("Cache meals lost to raids", String.valueOf(f.cacheMealsLost)));
        info.add(row("Smoking failures", String.valueOf(f.smokeFailures)));
        Knowledge.Status status = sim.knowledge.status(sim, Knowledge.Craft.PRESERVING);
        addHeader(nav, content, sim, "Food preserving", "food",
                "Preserved meals in store", String.valueOf((int) FoodPreserving.preservedMeals(sim)),
                CodexTheme.STAT_FOOD,
                status == Knowledge.Status.KNOWN ? "the craft is known" : "the craft is " + status.name().toLowerCase(),
                f.mealsSmoked + " meal" + (f.mealsSmoked == 1 ? "" : "s") + " smoked",
                f.cachesRaided + " cache raid" + (f.cachesRaided == 1 ? "" : "s"));
        addInfobox(content, context, info);
        addBody(content, context,
                "Fresh food turns in days. The camp learned to put it by: fish and meat hung in the "
                        + "smoke of the camp fire, food buried in the cool dark of the cave. Only the surplus "
                        + "is preserved — nothing is put by while the camp is short of today's meals. Smoked "
                        + "food keeps for weeks; cached food keeps three times as long as fresh. The craft "
                        + "itself lives in particular people: while someone alive knows how to keep food, it "
                        + "works; when the last knower dies, the keeping of food dies with them, and the "
                        + "stores thin until someone works it out again.");

        addSection(content, context, "Smoking");
        if (f.mealsSmoked == 0) {
            addBody(content, context, "Nothing smoked yet. When the fire is lit and there is more fresh fish "
                    + "or meat than the camp can eat today, someone hangs the surplus in the smoke until it "
                    + "is dark and dry. It costs firewood, and the smoke can go wrong — but smoked food "
                    + "keeps for weeks.");
        } else {
            addBody(content, context, f.mealsSmoked + " meal" + (f.mealsSmoked == 1 ? "" : "s")
                    + " smoked over the fire, all time, in " + f.smokeAttempts + " attempt"
                    + (f.smokeAttempts == 1 ? "" : "s") + ". "
                    + (int) FoodPreserving.smokedMeals(sim) + " smoked meal"
                    + (FoodPreserving.smokedMeals(sim) == 1 ? " is" : "s are") + " in store now."
                    + (f.smokeFailures > 0 ? " " + f.smokeFailures + " smoking" + (f.smokeFailures == 1 ? " went" : "s went")
                    + " wrong and the food was ruined." : ""));
        }

        addSection(content, context, "The cave cache");
        if (f.mealsCached == 0) {
            addBody(content, context, "Nothing cached yet. Fresh food can be buried in the cool dark of the "
                    + "cave, wrapped in leaves, under stones — up to " + (int) FoodPreserving.CACHE_CAP_MEALS
                    + " meals. It keeps three times as long there. But a cache left alone is found by "
                    + "something else, sometimes: rats, or crabs.");
        } else {
            addBody(content, context, f.mealsCached + " meal" + (f.mealsCached == 1 ? "" : "s")
                    + " cached in the cave, all time. " + (int) FoodPreserving.cachedMeals(sim)
                    + " cached meal" + (FoodPreserving.cachedMeals(sim) == 1 ? " is" : "s are")
                    + " in store now. " + f.cachesRaided + " raid" + (f.cachesRaided == 1 ? "" : "s")
                    + " took " + f.cacheMealsLost + " meal" + (f.cacheMealsLost == 1 ? "" : "s") + ".");
        }

        addSection(content, context, "The craft, and who holds it");
        StringBuilder kb = new StringBuilder();
        if (status == Knowledge.Status.KNOWN) {
            kb.append("Someone alive knows how to keep food, and the camp preserves at full rate. ");
        } else if (status == Knowledge.Status.LOST) {
            kb.append("No one left alive knows how to keep food. Smoking fails often now, and food spoils "
                    + "as fast as the island lets it, until someone works the craft out again. ");
        } else {
            kb.append("The craft of keeping food is held only in part — a fragment, or a book — and the "
                    + "work is slower and less certain than it was. ");
        }
        kb.append("Drying on the rack is the older way, and it still works alongside smoking and caching.");
        addBody(content, context, kb.toString());
        CodexEntity.allData(nav, content, "All data", sim.foodPreserving);
    }

    /**
     * v1.9.1 L2: Fire keeping — banking embers, the fire keeper's
     * duty, carrying fire to the signal fire, and starting over when
     * the fire is lost. Mirrors renderCivilization's structure:
     * header with key number (embers banked), infobox, sections,
     * then the tier-3 "All data" safety net on sim.fireKeeping.
     */
    public static void renderFireKeeping(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        FireKeeping k = sim.fireKeeping;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Embers banked", String.valueOf((int) k.bankedEmbers)));
        Person keeper = k.keeper(sim);
        info.add(row("Fire keeper", keeper == null ? "none" : keeper.firstName));
        info.add(row("Days with embers banked", String.valueOf(k.daysBanked)));
        info.add(row("Times relit from embers", String.valueOf(k.timesRelitFromEmbers)));
        info.add(row("Times the bank was lost", String.valueOf(k.timesLost)));
        info.add(row("Signal fires lit from the bank", String.valueOf(k.timesRelitSignal)));
        info.add(row("Keeper changes", String.valueOf(k.keeperChanges)));
        addHeader(nav, content, sim, "Fire keeping", "fire",
                "Embers banked", String.valueOf((int) k.bankedEmbers),
                CodexTheme.STAT_HEALTH,
                keeper == null ? "no fire keeper" : keeper.firstName + " keeps the fire",
                k.timesRelitFromEmbers + " relit from embers",
                k.timesLost + " bank" + (k.timesLost == 1 ? "" : "s") + " lost");
        addInfobox(content, context, info);
        addBody(content, context,
                "A fire is not a thing you light once and forget. While it burns hot, the keeper banks "
                        + "its embers in ash and clay — fire kept, not just fire lit. The bank fades every "
                        + "day, faster in rain, faster still with no keeper to tend it. When the fire goes "
                        + "out and the bank still holds, the camp can blow the embers back to flame without "
                        + "starting from nothing. When the bank is gone too, there is nothing left to coax "
                        + "back, and the fire has to be made from scratch again, exactly as on the first day.");

        addSection(content, context, "The banked embers");
        if (k.bankedEmbers <= 0) {
            addBody(content, context, "No embers banked now. Embers are banked while the fire burns hot — "
                    + "the keeper covers the coals with ash, and they wait under it, hot, for the next "
                    + "morning. A bank of 100 is a full pot of coals; a bank under 30 is too weak to carry "
                    + "anywhere.");
        } else {
            addBody(content, context, (int) k.bankedEmbers + " embers banked, out of 100. They have been "
                    + "banked on " + k.daysBanked + " day" + (k.daysBanked == 1 ? "" : "s") + ". The bank "
                    + "fades every day it is not fed by a hot fire, and rain hurries it.");
        }

        addSection(content, context, "The fire keeper");
        if (keeper == null) {
            addBody(content, context, "No fire keeper now. The keeper is the one who tends the fire and "
                    + "keeps the bank up — the awake adult at camp best at fire-making. When a keeper dies, "
                    + "the embers go untended until someone takes up the duty.");
        } else {
            addBody(content, context, keeper.firstName + " keeps the fire. " + k.keeperChanges
                    + " keeper change" + (k.keeperChanges == 1 ? "" : "s") + " since the camp began keeping "
                    + "fire this way. The keeper's tending adds a little heat to the fire each day, and "
                    + "holds the bank up longer than an untended one lasts.");
        }

        addSection(content, context, "Lost, and lit again");
        StringBuilder lb = new StringBuilder();
        lb.append("The fire has been lit again from banked embers ").append(k.timesRelitFromEmbers)
                .append(k.timesRelitFromEmbers == 1 ? " time. " : " times. ");
        lb.append("The bank has been lost altogether ").append(k.timesLost)
                .append(k.timesLost == 1 ? " time. " : " times. ");
        if (k.timesRelitSignal > 0) {
            lb.append("Fire has been carried from the bank to the signal fire ").append(k.timesRelitSignal)
                    .append(k.timesRelitSignal == 1 ? " time" : " times")
                    .append(" — a coal in a clay pot, instead of a new fire made from nothing.");
        } else {
            lb.append("No fire has been carried to the signal fire yet — that takes a bank of at least 30, "
                    + "and a signal fire built but unlit.");
        }
        addBody(content, context, lb.toString());
        CodexEntity.allData(nav, content, "All data", sim.fireKeeping);
    }
    /**
     * v1.9.1 longevity L3: Treatment — care for the sick and injured,
     * the healing lore and who carries it, and births attended.
     * Mirrors renderWorldMovingOn's structure: header with key number
     * (tendings given), infobox, sections, then the tier-3 "All data"
     * safety net on sim.treatment.
     */
    public static void renderTreatment(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        Treatment t = sim.treatment;
        Person top = t.topHealer(sim);
        Person app = t.apprentice(sim);
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Healer", top == null ? "none yet" : top.firstName + " (lore " + (int) t.loreOf(top.id) + ")"));
        info.add(row("Apprentice", app == null ? "none" : app.firstName + " (lore " + (int) t.loreOf(app.id) + ")"));
        info.add(row("Camp lore", String.valueOf((int) t.campLore(sim))));
        info.add(row("Tendings given", String.valueOf(t.treatmentsGiven)));
        info.add(row("Infections treated", String.valueOf(t.infectionsTreated)));
        info.add(row("Fevers broken", String.valueOf(t.feversBroken)));
        info.add(row("Wounds dressed", String.valueOf(t.woundsDressed)));
        info.add(row("Births attended", String.valueOf(t.birthsAttended)));
        info.add(row("Healers trained", String.valueOf(t.healersTrained)));
        info.add(row("Lore lost with a healer", String.valueOf(t.knowledgeLostEvents)));
        addHeader(nav, content, sim, "Treatment", "treatment",
                "Tendings", String.valueOf(t.treatmentsGiven),
                CodexTheme.STAT_HEALTH,
                t.feversBroken + " fever" + (t.feversBroken == 1 ? "" : "s") + " broken",
                t.birthsAttended + " birth" + (t.birthsAttended == 1 ? "" : "s") + " attended",
                t.knowledgeLostEvents + " lore loss" + (t.knowledgeLostEvents == 1 ? "" : "es"));
        addInfobox(content, context, info);
        addBody(content, context,
                "The sick are not left to the fever alone any more. Someone in camp "
                        + "knows the healing lore — which leaves to boil, which poultice for a "
                        + "fever, how to clean a wound so it closes instead of turning — and "
                        + "that knowledge lives on the person who carries it, not in a book. "
                        + "When the healer dies, what they knew dies with them, until someone "
                        + "else learns it again the slow way, by watching and by trying.");

        addSection(content, context, "The healing lore");
        if (top == null) {
            addBody(content, context, "No one in camp yet knows the healing lore. The sick are "
                    + "tended by whoever is nearest, and guesswork.");
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("The lore rests with ").append(top.firstName)
                    .append(" (lore ").append((int) t.loreOf(top.id)).append("). ");
            if (app != null) {
                sb.append(app.firstName).append(" is learning it by watching (lore ")
                        .append((int) t.loreOf(app.id)).append("). ");
            }
            if (t.knowledgeLostEvents > 0) {
                sb.append("The lore has been lost with a healer ")
                        .append(t.knowledgeLostEvents)
                        .append(t.knowledgeLostEvents == 1 ? " time" : " times")
                        .append(" — what was known had to be learned again.");
            }
            addBody(content, context, sb.toString().trim());
        }

        addSection(content, context, "The sick, tended");
        {
            StringBuilder sb = new StringBuilder();
            int sick = 0;
            for (Person p : sim.people) {
                if (!p.alive || p.ageYears == 0) continue;
                String worst = p.worstConditionText();
                if ("healthy".equals(worst)) continue;
                sick++;
                sb.append("\u2022 ").append(p.firstName).append(" — ").append(worst).append(". ");
            }
            if (sick == 0) {
                addBody(content, context, "Nobody is sick right now. The healer's hands are idle — for today.");
            } else {
                addBody(content, context, sb.toString().trim());
            }
        }

        addSection(content, context, "Births attended");
        if (t.attendantByMother.isEmpty()) {
            addBody(content, context, "No birth has had an attendant yet. When a woman comes "
                    + "within a fortnight of her due date, the healer promises to sit with her.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Integer, Integer> e : t.attendantByMother.entrySet()) {
                Person mother = sim.getPerson(e.getKey());
                Person attendant = sim.getPerson(e.getValue());
                Long minute = t.attendantMinute.get(e.getKey());
                sb.append("\u2022 ").append(mother == null ? "Someone" : mother.firstName)
                        .append(" — attended by ").append(attendant == null ? "someone" : attendant.firstName)
                        .append(", day ").append(minute == null ? "?" : dayOf(minute)).append(". ");
            }
            addBody(content, context, sb.toString().trim());
        }
        CodexEntity.allData(nav, content, "All data", sim.treatment);
    }

    /**
     * v1.9.1 longevity L4: Pair formation — households, pairing off,
     * and the children born into them. Mirrors renderWorldMovingOn's
     * structure: header with key number (households standing),
     * infobox, sections, then the tier-3 "All data" safety net on
     * sim.pairFormation.
     */
    public static void renderPairFormation(CodexNav nav, Sim sim, LinearLayout content) {
        Context context = ctx(nav);
        PairFormation pf = sim.pairFormation;
        List<CodexWidgets.InfoRow> info = new ArrayList<>();
        info.add(row("Households standing", String.valueOf(pf.activeHouseholds())));
        info.add(row("Households formed", String.valueOf(pf.householdsFormed)));
        info.add(row("Households ended", String.valueOf(pf.householdsEnded)));
        info.add(row("Children born into households", String.valueOf(pf.childrenBornInHouseholds)));
        info.add(row("Times two people were drawn closer", String.valueOf(pf.pairingsNudged)));
        info.add(row("Island-born adults", String.valueOf(pf.secondGenAdults(sim))));
        info.add(row("Island-born in total", String.valueOf(pf.islandBornCount(sim))));
        addHeader(nav, content, sim, "Households", "households",
                "Households", String.valueOf(pf.activeHouseholds()),
                CodexTheme.STAT_HEALTH,
                pf.childrenBornInHouseholds + " child" + (pf.childrenBornInHouseholds == 1 ? "" : "ren") + " born into households",
                pf.secondGenAdults(sim) + " island-born adult" + (pf.secondGenAdults(sim) == 1 ? "" : "s"),
                pf.householdsEnded + " household" + (pf.householdsEnded == 1 ? "" : "s") + " ended");
        addInfobox(content, context, info);
        addBody(content, context,
                "The camp is not just ten people under shared roofs any more. Adults "
                        + "pair off, make a household together — their own corner of the camp, "
                        + "their own fire to keep — and the children born into those households "
                        + "are the second generation, growing up on the island instead of "
                        + "arriving on it. A household ends when a partner dies or sails away; "
                        + "the survivor keeps the house alone, and may pair again after the "
                        + "mourning month. A couple who share a household spend the night "
                        + "together more often than a couple who only meet — they live together, "
                        + "eat together, and sleep under the same roof.");

        addSection(content, context, "Households standing");
        {
            StringBuilder sb = new StringBuilder();
            int standing = 0;
            for (PairFormation.Household h : pf.households) {
                if (!h.active()) continue;
                standing++;
                Person a = sim.getPerson(h.aId);
                Person b = sim.getPerson(h.bId);
                sb.append("\u2022 ").append(a == null ? "Someone" : a.firstName)
                        .append(" and ").append(b == null ? "someone" : b.firstName)
                        .append(", since day ").append(dayOf(h.formedMinute));
                if (h.marriedMinute >= 0) sb.append(", married day ").append(dayOf(h.marriedMinute));
                if (!h.children.isEmpty()) {
                    sb.append(" — ").append(h.children.size())
                            .append(h.children.size() == 1 ? " child: " : " children: ");
                    for (int i = 0; i < h.children.size(); i++) {
                        Person child = sim.getPerson(h.children.get(i));
                        if (i > 0) sb.append(", ");
                        sb.append(child == null ? "?" : child.firstName);
                    }
                }
                sb.append(". ");
            }
            if (standing == 0) {
                addBody(content, context, "No household has formed yet — the camp still lives "
                        + "as single people under shared roofs.");
            } else {
                addBody(content, context, sb.toString().trim());
            }
        }

        addSection(content, context, "Households ended");
        {
            StringBuilder sb = new StringBuilder();
            int ended = 0;
            for (PairFormation.Household h : pf.households) {
                if (h.active()) continue;
                ended++;
                Person a = sim.getPerson(h.aId);
                Person b = sim.getPerson(h.bId);
                sb.append("\u2022 ").append(a == null ? "Someone" : a.firstName)
                        .append(" and ").append(b == null ? "someone" : b.firstName)
                        .append(", ended day ").append(dayOf(h.endedMinute))
                        .append(" — ").append(h.endReason).append(". ");
            }
            if (ended == 0) {
                addBody(content, context, "No household has ended yet.");
            } else {
                addBody(content, context, sb.toString().trim());
            }
        }

        addSection(content, context, "The second generation");
        {
            int gen2 = pf.secondGenAdults(sim);
            StringBuilder sb = new StringBuilder();
            sb.append(pf.islandBornCount(sim)).append(" children have been born on the island; ")
                    .append(gen2).append(gen2 == 1 ? " has" : " have").append(" come of age (18). ");
            int named = 0;
            for (Person p : sim.people) {
                if (p.motherId < 0 || !p.alive) continue;
                if (!com.castaway.sim.engine.Development.isAdult(p)) continue;
                if (named == 0) sb.append("Grown up on the island: ");
                else sb.append(", ");
                sb.append(p.firstName);
                named++;
            }
            if (named > 0) sb.append(". ");
            addBody(content, context, sb.toString().trim());
        }
        CodexEntity.allData(nav, content, "All data", sim.pairFormation);
    }

    /** "1 raft", "3 rafts", "2 launches". */
    private static String count(int n, String noun) {
        return n + " " + (n == 1 ? noun : noun.endsWith("ch") ? noun + "es" : noun + "s");
    }
}

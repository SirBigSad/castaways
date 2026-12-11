package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.TypedValue;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Aliveness;
import com.castaway.sim.engine.Customs;
import com.castaway.sim.engine.Decomposition;
import com.castaway.sim.engine.Escape;
import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Faction;
import com.castaway.sim.engine.FoodItem;
import com.castaway.sim.engine.FoodLocation;
import com.castaway.sim.engine.Forest;
import com.castaway.sim.engine.Island;
import com.castaway.sim.engine.IslandPast;
import com.castaway.sim.engine.NightSenses;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.SmallWorld;
import com.castaway.sim.engine.Structure;
import com.castaway.sim.engine.Tool;
import com.castaway.sim.engine.ToolWear;
import com.castaway.sim.engine.Types;
import com.castaway.sim.engine.Units;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Codex entry pages, set A: Place, Faction, Tool, Food stores, Camp
 * (CODEX-DESIGN.md 9.1 generic entity template: header, key number,
 * chips, infobox, sections, timeline, "All data").
 *
 * <p>Each method restyles one {@code MainActivity.render*} method — the
 * spec methods are the authority for <i>what</i> appears; this file is
 * only <i>how</i> it looks. No section the spec shows is dropped.
 * Every method ends with {@link CodexEntity#allData} (Tier 3, doc 8.5),
 * except the three error branches (undiscovered place, no such faction,
 * no such tool), which have no entity object to list — and, for the
 * undiscovered place, listing island data would leak what the group
 * has not found yet.
 *
 * <p>Key numbers (doc 9.2 — survival/danger first, then quantity, then
 * progress, then identity):
 * <ul>
 *   <li>Place — resources count (quantity). The doc's danger level has
 *       no engine source (inventory B-3 / finding b: no Location danger
 *       0–5 exists anywhere in the sim), so no danger number is shown
 *       or invented.</li>
 *   <li>Faction — member count (quantity).</li>
 *   <li>Tool — condition % (survival/durability of the tool).</li>
 *   <li>Food stores — total meals in store (quantity).</li>
 *   <li>Camp — population alive (quantity).</li>
 * </ul>
 *
 * <p>Faction chips: the engine holds no leader, morale or stance field
 * (inventory B-1/B-6, {@code Faction} has id, name, members, beliefs,
 * tensions, formedMinute, mergedIntoId, active only), so all three are
 * derived from real fields and labelled as such in the report: leader
 * is the camp council leader ({@code Customs.leader}) when they belong
 * to this faction, otherwise "—"; morale is the mean
 * {@code Mind.morale} of living members; stance is read off the
 * faction's beliefs (bold / cautious / sharing / self-reliant /
 * caring for the weak / loyal / work first).
 *
 * <p>Place descriptions and per-place resource lists are the static
 * prose/maps from the spec methods, copied verbatim so the page keeps
 * showing exactly what it showed. The tool picture uses
 * {@code nav.thingImage} and is skipped when missing — the same
 * null-skip pattern the spec's event thumbnails use in log rows.
 *
 * <p>Presentation only from {@link CodexWidgets} + {@link CodexTheme}:
 * no raw hex, font name or spacing value lives here. Read-only Sim
 * access, no RNG consumed, no state mutated. Plain Java + framework
 * Views only, minSdk 26.
 */
public final class CodexPagesA {

    private CodexPagesA() {}

    // ------------------------------------------------------------------ place

    /**
     * Place entry (spec: {@code MainActivity.renderPlace}, inventory
     * rows 162–175). Undiscovered places stay a silhouette with
     * {@code ???} — the spec's undiscovered page, restyled, with no
     * data leaked.
     */
    public static void renderPlace(CodexNav nav, Sim sim, LinearLayout content,
            Types.Place place) {
        Context ctx = nav.context();
        if (place == null || !sim.island.isDiscovered(place)) {
            content.addView(titleText(ctx, "Undiscovered"));
            content.addView(bodyText(ctx,
                    "The group has not found this place yet. It will appear here once they do."));
            return;
        }
        long discoveredMinute = sim.island.discoveredMinute[place.ordinal()];
        int hereCount = 0;
        for (Person p : sim.alivePeople()) {
            if (p.location == place) {
                hereCount++;
            }
        }
        // v2.0 Phase 1: resources come from the engine table
        // (Island.placeResourcesAt), not the old static list.
        Types.Resource[] placeResources = sim.island.placeResourcesAt(place);
        int resourceCount = placeResources == null ? 0 : placeResources.length;
        int danger = Island.placeDanger(sim, place);

        addHeader(nav, sim, content, pretty(place.name()));
        Bitmap placeBmp = null;
        try {
            placeBmp = nav.placeImage(place);
        } catch (Exception ignored) {
            // No image — the page stays text-only, exactly as before.
        }
        if (placeBmp != null) {
            content.addView(pictureView(ctx, placeBmp));
            content.addView(smallText(ctx, discoveredMinute > 0
                    ? "Discovered " + fmtSimMinute(sim, discoveredMinute) + "."
                    : "Known since day 1."));
        }
        addKeyNumber(ctx, content, "Resources here", String.valueOf(resourceCount),
                CodexTheme.STAT_FOOD);
        // v2.0 Phase 1: danger is the place page's key number
        // (display-inventory row 163's documented gap).
        addKeyNumber(ctx, content, "Danger", danger + " / 100",
                CodexTheme.STAT_DANGER);
        List<TextView> chips = new ArrayList<>();
        chips.add(CodexWidgets.statChip(ctx, "People here", String.valueOf(hereCount),
                CodexTheme.STAT_HEALTH, null));
        chips.add(CodexWidgets.chip(ctx, discoveredMinute > 0
                ? "Discovered day " + dayOf(discoveredMinute) : "Known since day 1"));
        addChipsRow(ctx, content, chips);

        List<CodexWidgets.InfoRow> infoRows = new ArrayList<>();
        infoRows.add(new CodexWidgets.InfoRow("People here", String.valueOf(hereCount)));
        infoRows.add(new CodexWidgets.InfoRow("Resources", String.valueOf(resourceCount)));
        infoRows.add(new CodexWidgets.InfoRow("Danger", danger + " / 100"));
        content.addView(CodexWidgets.infobox(ctx, infoRows));

        String description = placeDescription(place);
        if (description != null && !description.isEmpty()) {
            content.addView(bodyText(ctx, description));
        }
        if (Sim.V17_G5_NIGHT_SENSES) {
            content.addView(bodyText(ctx, NightSenses.atmosphere(sim, place)));
        }
        if (sim.faithArt.isSacred(place)) {
            content.addView(bodyText(ctx,
                    "Sacred ground: " + sim.faithArt.sacredReason(place) + "."));
            Structure shrine = sim.faithArt.shrineAt(sim, place);
            if (shrine != null && shrine.description != null && !shrine.description.isEmpty()) {
                content.addView(bodyText(ctx,
                        "A shrine stands here — " + shrine.description + "."));
            }
        }
        if (place == Types.Place.JUNGLE && sim.islandPast.ruinsFound) {
            content.addView(bodyText(ctx, "Old ruins stand here — low walls, a hearth, "
                    + "steps going nowhere. People lived on this island long before "
                    + "the ten arrived."));
            content.addView(nav.link("The island's past — ruins, carvings, and old bones",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_PAST, 0);
                        }
                    }));
        }
        if (place == Types.Place.BEACH && sim.islandPast.wreckPiecesFound > 0) {
            content.addView(bodyText(ctx, "Pieces of the wreck's story have washed up here: "
                    + sim.islandPast.wreckPiecesFound + " of " + IslandPast.WRECK_PIECES.length
                    + " found."
                    + (sim.islandPast.wreckPiecesFound >= IslandPast.WRECK_PIECES.length
                            ? " The boat was the MARISOL." : "")));
            content.addView(nav.link("The wreck's story — every piece found so far",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_PAST, 0);
                        }
                    }));
        }

        // v2.0 Phase 2a: Valley terraces, turtle nesting, new stocks —
        // one body line (or section) per new place, from live engine state.
        if (place == Types.Place.VALLEY) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Terraces"));
            for (String line : sim.livelihood.valleyCodexLines(sim)) {
                content.addView(bodyText(ctx, line));
            }
        }
        if (place == Types.Place.FAR_BEACH) {
            java.util.List<String> ecoLines = sim.ecology.wildlifeCodexLines(sim);
            if (ecoLines.size() >= 2) {
                content.addView(bodyText(ctx, ecoLines.get(ecoLines.size() - 2)));
            }
            content.addView(bodyText(ctx, "Reef fish: "
                    + (int) sim.wildlifePopulations.total(Types.Wildlife.REEF_FISH)
                    + " off this shore, breeding year-round."));
        }
        if (place == Types.Place.MANGROVE) {
            content.addView(bodyText(ctx, "Mudfish: "
                    + (int) sim.wildlifePopulations.total(Types.Wildlife.MUDFISH)
                    + " in the lagoon. Mangrove crabs: "
                    + (int) sim.wildlifePopulations.total(Types.Wildlife.MANGROVE_CRAB)
                    + " in the mud."));
        }
        if (place == Types.Place.DEEP_JUNGLE) {
            int bananas = 0, chestnuts = 0;
            double deepFruit = 0;
            for (Forest.Tree t : sim.forest.trees) {
                if (t.place != Types.Place.DEEP_JUNGLE || !t.alive) continue;
                if (t.species == Forest.Species.BANANA) { bananas++; deepFruit += t.fruit; }
                else if (t.species == Forest.Species.CHESTNUT) { chestnuts++; deepFruit += t.fruit; }
            }
            content.addView(bodyText(ctx, "Banana plants: " + bananas
                    + ". Chestnut trees: " + chestnuts + ". " + (int) deepFruit
                    + " meals of fruit and nuts hanging here."));
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "Who is here now"));
        boolean anyone = false;
        for (Person p : sim.alivePeople()) {
            if (p.location == place) {
                anyone = true;
                personActivityRow(nav, sim, content, p);
            }
        }
        if (!anyone) {
            content.addView(bodyText(ctx, "No one is here right now."));
        }

        if (placeResources != null && placeResources.length > 0) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Resources here"));
            List<CodexWidgets.InfoRow> resourceRows = new ArrayList<>();
            for (Types.Resource resource : placeResources) {
                // v2.0 Phase 1: the per-place stock, not the island total.
                double qty = sim.island.placeResource(place, resource);
                String value = resource == Types.Resource.FRESH_WATER
                        ? Units.gallonsWhole(qty)
                        : String.format(Locale.US, "%.0f", qty);
                resourceRows.add(new CodexWidgets.InfoRow(pretty(resource.name()), value));
            }
            content.addView(CodexWidgets.infobox(ctx, resourceRows));
        }

        boolean anyStruct = false;
        for (Structure s : sim.island.structures) {
            if (s.place == place) {
                if (!anyStruct) {
                    content.addView(CodexWidgets.sectionHeader(ctx, "Built here"));
                    anyStruct = true;
                }
                LinearLayout card = CodexWidgets.entryCard(ctx);
                card.addView(bodyText(ctx, pretty(s.type.name())
                        + " · condition " + (int) s.condition + "%"
                        + " · built day " + dayOf(s.builtMinute)));
                if (s.description != null && !s.description.isEmpty()) {
                    card.addView(smallText(ctx, s.description));
                }
                content.addView(card);
            }
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "Seen in log"));
        List<String> hereSmall = new ArrayList<>();
        for (Forest.Tree tree : sim.forest.trees) {
            if (tree.place == place && tree.alive && tree.isNamed()) {
                hereSmall.add(tree.displayName() + " (" + tree.stageName() + ")");
            }
        }
        for (SmallWorld.AntColony colony : sim.smallWorld.colonies) {
            if (colony.place == place) {
                hereSmall.add(colony.name + " — an ant colony");
            }
        }
        for (SmallWorld.NotableFish fish : sim.smallWorld.notableFish) {
            if (fish.place == place && !fish.caught) {
                hereSmall.add(fish.name + " — a notable fish");
            }
        }
        if (!hereSmall.isEmpty()) {
            content.addView(CodexWidgets.sectionHeader(ctx, "The small world here"));
            LinearLayout smallWorldCard = CodexWidgets.entryCard(ctx);
            for (String line : hereSmall) {
                smallWorldCard.addView(bodyText(ctx, "• " + line));
            }
            content.addView(smallWorldCard);
        }
        String needle = pretty(place.name()).toLowerCase(Locale.US);
        List<EventLog.Entry> here = new ArrayList<>();
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (e.text != null && e.text.toLowerCase(Locale.US).contains(needle)) {
                here.add(e);
            }
        }
        if (here.isEmpty()) {
            content.addView(bodyText(ctx, "Nothing in the log mentions this place yet."));
        } else {
            logRows(nav, sim, content, here, 20);
        }

        List<String> cats = new ArrayList<>();
        cats.add(pretty(place.name()));
        for (String d : new String[]{"Beach", "Jungle", "Stream"}) {
            if (!cats.contains(d)) {
                cats.add(d);
            }
        }
        categoriesFooter(nav, ctx, content, cats);
        CodexEntity.allData(nav, content, "All data", sim.island);
    }

    // ---------------------------------------------------------------- faction

    /**
     * Faction entry (spec: {@code MainActivity.renderFaction}, inventory
     * rows 176–185). Key number: member count. Chips: leader, morale,
     * stance — all three derived from real fields (see class doc).
     */
    public static void renderFaction(CodexNav nav, Sim sim, LinearLayout content,
            int factionId) {
        Context ctx = nav.context();
        Faction f = null;
        for (Faction cand : sim.factions) {
            if (cand.id == factionId) {
                f = cand;
            }
        }
        if (f == null) {
            content.addView(titleText(ctx, "No such faction"));
            content.addView(bodyText(ctx, "That group no longer exists — or never did."));
            return;
        }
        final Faction faction = f;

        addHeader(nav, sim, content, faction.name);
        Bitmap factionBmp = null;
        try {
            factionBmp = nav.thingImage("Faction forming");
        } catch (Exception ignored) {
            // No image — the page stays text-only, exactly as before.
        }
        if (factionBmp != null) {
            content.addView(pictureView(ctx, factionBmp));
        }
        addKeyNumber(ctx, content, "Members", String.valueOf(faction.memberIds.size()),
                CodexTheme.TEXT_PRIMARY);

        String leaderName = "—";
        Person councilLeader = sim.customs.leader(sim);
        if (councilLeader != null && faction.memberIds.contains(councilLeader.id)) {
            leaderName = councilLeader.firstName;
        }
        String moraleText = "—";
        double moraleSum = 0;
        int moraleCount = 0;
        for (int memberId : faction.memberIds) {
            Person member = sim.getPerson(memberId);
            if (member != null && member.alive) {
                moraleSum += member.mind.morale;
                moraleCount++;
            }
        }
        if (moraleCount > 0) {
            moraleText = String.valueOf((int) Math.round(moraleSum / moraleCount)) + "%";
        }
        List<TextView> chips = new ArrayList<>();
        chips.add(CodexWidgets.chip(ctx, "Leader: " + leaderName));
        chips.add(CodexWidgets.statChip(ctx, "Morale", moraleText,
                CodexTheme.STAT_ENERGY, null));
        chips.add(CodexWidgets.chip(ctx, "Stance: " + factionStance(faction)));
        addChipsRow(ctx, content, chips);

        List<CodexWidgets.InfoRow> infoRows = new ArrayList<>();
        infoRows.add(new CodexWidgets.InfoRow("Formed", fmtSimMinute(sim, faction.formedMinute)));
        infoRows.add(new CodexWidgets.InfoRow("Members",
                String.valueOf(faction.memberIds.size())));
        infoRows.add(new CodexWidgets.InfoRow("Status", faction.active ? "Active"
                : (faction.mergedIntoId >= 0 ? "Merged" : "Fallen apart")));
        content.addView(CodexWidgets.infobox(ctx, infoRows));

        if (!faction.active) {
            content.addView(bodyText(ctx,
                    "This group has fallen apart. Its members went their own ways."));
        }
        if (faction.mergedIntoId >= 0) {
            for (Faction other : sim.factions) {
                if (other.id == faction.mergedIntoId) {
                    LinearLayout mergedRow = new LinearLayout(ctx);
                    mergedRow.setOrientation(LinearLayout.HORIZONTAL);
                    mergedRow.setLayoutParams(matchWrap());
                    mergedRow.addView(bodyText(ctx, "Merged into "));
                    mergedRow.addView(nav.factionLink(other));
                    content.addView(mergedRow);
                    break;
                }
            }
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "Members"));
        if (faction.memberIds.isEmpty()) {
            content.addView(bodyText(ctx, "No members left."));
        }
        for (int memberId : faction.memberIds) {
            Person p = sim.getPerson(memberId);
            if (p == null) {
                continue;
            }
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(matchWrap());
            row.addView(nav.personLink(p));
            if (!p.alive) {
                row.addView(bodyText(ctx, " · died"));
            }
            content.addView(row);
        }

        if (!faction.beliefs.isEmpty()) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Shared beliefs"));
            LinearLayout card = CodexWidgets.entryCard(ctx);
            for (String belief : faction.beliefs) {
                card.addView(bodyText(ctx, "• " + belief));
            }
            content.addView(card);
        }

        if (!faction.tensions.isEmpty()) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Tensions"));
            LinearLayout card = CodexWidgets.entryCard(ctx);
            for (Map.Entry<Integer, String> e : faction.tensions.entrySet()) {
                Faction other = null;
                for (Faction cand : sim.factions) {
                    if (cand.id == e.getKey()) {
                        other = cand;
                    }
                }
                if (other != null) {
                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setLayoutParams(matchWrap());
                    row.addView(nav.factionLink(other));
                    row.addView(bodyText(ctx, " — " + e.getValue()));
                    card.addView(row);
                } else {
                    card.addView(bodyText(ctx, e.getValue()));
                }
            }
            content.addView(card);
        }

        String powerLine = sim.loveGriefPower.factionPowerLine(sim, faction);
        if (Sim.V17_G6_LOVE_GRIEF_POWER && powerLine != null && !powerLine.isEmpty()) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Power"));
            LinearLayout powerCard = CodexWidgets.entryCard(ctx);
            powerCard.addView(bodyText(ctx, powerLine));
            content.addView(powerCard);
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "In the log"));
        List<EventLog.Entry> about = new ArrayList<>();
        for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
            if (EventLog.FACTION.equals(e.category)
                    && e.text != null && e.text.contains(faction.name)) {
                about.add(e);
            }
        }
        if (about.isEmpty()) {
            content.addView(bodyText(ctx, "Nothing in the log about this group yet."));
        } else {
            logRows(nav, sim, content, about, 20);
        }

        List<String> cats = new ArrayList<>();
        if (faction.active) {
            cats.add(faction.name);
        }
        for (int memberId : faction.memberIds) {
            Person mp = sim.getPerson(memberId);
            if (mp != null) {
                cats.add(mp.firstName);
                break;
            }
        }
        if (cats.isEmpty()) {
            cats.add("Raft");
        }
        categoriesFooter(nav, ctx, content, cats);
        CodexEntity.allData(nav, content, "All data", faction);
    }

    /** Stance read off the faction's beliefs (no stance field exists). */
    private static String factionStance(Faction faction) {
        if (faction.hasBelief(Faction.Belief.BOLDNESS)) {
            return "Bold";
        }
        if (faction.hasBelief(Faction.Belief.CAUTION)) {
            return "Cautious";
        }
        if (faction.hasBelief(Faction.Belief.SHARING)) {
            return "Sharing";
        }
        if (faction.hasBelief(Faction.Belief.SELF_RELIANCE)) {
            return "Self-reliant";
        }
        if (faction.hasBelief(Faction.Belief.CARE_FOR_WEAK)) {
            return "Caring for the weak";
        }
        if (faction.hasBelief(Faction.Belief.LOYALTY)) {
            return "Loyal";
        }
        if (faction.hasBelief(Faction.Belief.WORK_FIRST)) {
            return "Work first";
        }
        if (!faction.beliefs.isEmpty()) {
            return faction.beliefs.get(0);
        }
        return "—";
    }

    // ------------------------------------------------------------------- tool

    /**
     * Tool entry (spec: {@code MainActivity.renderTool}, inventory rows
     * 186–191). Key number: condition %. The tool picture comes from
     * {@code nav.thingImage} and is skipped when missing.
     */
    public static void renderTool(CodexNav nav, Sim sim, LinearLayout content,
            int toolIndex) {
        Context ctx = nav.context();
        if (toolIndex < 0 || toolIndex >= sim.island.tools.size()) {
            content.addView(titleText(ctx, "No such tool"));
            content.addView(bodyText(ctx, "That tool is gone — broken, lost, or never made."));
            return;
        }
        final Tool tool = sim.island.tools.get(toolIndex);

        content.addView(entryHeaderRow(ctx, pretty(tool.type.name()),
                CodexWidgets.Glyph.TOOL, "Tool", "Codex"));
        content.addView(smallText(ctx, fmtIslandTime(sim)));
        Bitmap thingBmp = null;
        try {
            thingBmp = nav.thingImage(pretty(tool.type.name()));
        } catch (Exception ignored) {
            // No image — the page stays text-only, exactly as before.
        }
        if (thingBmp != null) {
            content.addView(pictureView(ctx, thingBmp));
        }
        int conditionColor = tool.condition >= 60 ? CodexTheme.STAT_HEALTH
                : tool.condition >= 35 ? CodexTheme.STAT_FOOD : CodexTheme.STAT_DANGER;
        addKeyNumber(ctx, content, "Condition", (int) tool.condition + "%", conditionColor);

        String ownerName = "Shared";
        Person toolOwner = null;
        if (tool.ownerId >= 0) {
            toolOwner = sim.getPerson(tool.ownerId);
            if (toolOwner != null) {
                ownerName = toolOwner.fullName();
            }
        }
        List<CodexWidgets.InfoRow> infoRows = new ArrayList<>();
        infoRows.add(new CodexWidgets.InfoRow("Condition", (int) tool.condition + "%"));
        infoRows.add(new CodexWidgets.InfoRow("Owner", ownerName));
        content.addView(CodexWidgets.infobox(ctx, infoRows));

        // Mockup fact chips, from real fields only: who owns it and
        // the condition band (same thresholds as the key number).
        List<TextView> factChips = new ArrayList<>();
        factChips.add(CodexWidgets.chip(ctx, toolOwner != null
                ? "Owner " + toolOwner.firstName : "Shared"));
        factChips.add(CodexWidgets.chip(ctx, conditionBand(tool.condition)));
        addChipsRow(ctx, content, factChips);

        // Mockup DISCOVERED card: the tool's description (its origin
        // line) plus who made it — the owner is the maker.
        LinearLayout discovered = CodexWidgets.entryCard(ctx);
        discovered.addView(CodexWidgets.sectionHeader(ctx, "Discovered"));
        if (tool.description != null && !tool.description.isEmpty()) {
            discovered.addView(bodyText(ctx, tool.description));
        }
        if (tool.ownerId >= 0 && toolOwner != null) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(matchWrap());
            // "Made by " must be weighted, not match-parent: a
            // match-parent first child in a horizontal row takes the
            // whole width and pushes the person link off-screen (the
            // link rendered invisible until this fix).
            TextView madeBy = bodyText(ctx, "Made by ");
            madeBy.setLayoutParams(weighted());
            row.addView(madeBy);
            row.addView(nav.personLink(toolOwner));
            discovered.addView(row);
        } else {
            discovered.addView(bodyText(ctx, "A shared camp tool — anyone may use it."));
        }
        content.addView(discovered);
        content.addView(nav.link("All tools & food stores",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_CAMP, 0);
                    }
                }));
        List<String> cats = new ArrayList<>();
        cats.add(pretty(tool.type.name()));
        if (tool.ownerId >= 0 && toolOwner != null) {
            cats.add(toolOwner.firstName);
        }
        categoriesFooter(nav, ctx, content, cats);
        CodexEntity.allData(nav, content, "All data", tool);
    }

    // ------------------------------------------------------------------- food

    /**
     * Food stores entry (spec: {@code MainActivity.renderFood}, inventory
     * rows 192–196). Key number: total meals in store. Per-kind cards
     * follow the mockup entry pattern (icon tile + title + category
     * chips, IN STOCK key number, fact chips for spoilage and item
     * count) and keep the real {@code FoodItem} values — meals, litres,
     * spoils — plus one line per stored item naming its source, boiled /
     * dried / salted state, cache place and mould stage; the same fields
     * are also carried in full by "All data" below.
     */
    public static void renderFood(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        addHeader(nav, sim, content, "Food stores");
        double totalMeals = sim.island.totalMeals(sim.elapsedMinutes);
        double water = sim.island.storedWaterLitres(sim.elapsedMinutes);
        addKeyNumber(ctx, content, "Meals in store", String.valueOf((int) totalMeals),
                CodexTheme.STAT_FOOD);
        List<CodexWidgets.InfoRow> totalsRows = new ArrayList<>();
        totalsRows.add(new CodexWidgets.InfoRow("Meals in store",
                String.valueOf((int) totalMeals)));
        totalsRows.add(new CodexWidgets.InfoRow("Water stored", Units.gallons(water)));
        totalsRows.add(new CodexWidgets.InfoRow("Salvage meals left",
                String.valueOf(sim.island.salvageMealsLeft)));
        totalsRows.add(new CodexWidgets.InfoRow("Preserved in store",
                (int) com.castaway.sim.engine.FoodPreserving.preservedMeals(sim) + " meals (smoked "
                        + (int) com.castaway.sim.engine.FoodPreserving.smokedMeals(sim) + ", cached "
                        + (int) com.castaway.sim.engine.FoodPreserving.cachedMeals(sim) + ")"));
        content.addView(CodexWidgets.infobox(ctx, totalsRows));

        Map<Types.FoodKind, double[]> byKind = new HashMap<>();
        Map<Types.FoodKind, Long> earliest = new HashMap<>();
        for (FoodItem food : sim.island.foodStores) {
            if (food.isSpoiled(sim.elapsedMinutes)) {
                continue;
            }
            double[] agg = byKind.get(food.kind);
            if (agg == null) {
                agg = new double[2];
                byKind.put(food.kind, agg);
            }
            agg[0] += food.meals;
            agg[1] += food.litres;
            Long cur = earliest.get(food.kind);
            if (cur == null || food.expiryMinute < cur) {
                earliest.put(food.kind, food.expiryMinute);
            }
        }
        if (byKind.isEmpty()) {
            content.addView(bodyText(ctx, "The stores are empty."));
            categoriesFooter(nav, ctx, content, Arrays.asList("Raft", "Book"));
        } else {
            content.addView(CodexWidgets.sectionHeader(ctx, "By kind"));
            List<Types.FoodKind> kinds = new ArrayList<>(byKind.keySet());
            Collections.sort(kinds, new Comparator<Types.FoodKind>() {
                @Override public int compare(Types.FoodKind a, Types.FoodKind b) {
                    return a.name().compareTo(b.name());
                }
            });
            for (Types.FoodKind kind : kinds) {
                double[] agg = byKind.get(kind);
                LinearLayout card = CodexWidgets.entryCard(ctx);
                // Mockup entry pattern: icon tile + title + category
                // chips, IN STOCK key number, fact chips. The per-item
                // lines below stay (source / state / cache / mould).
                card.addView(entryHeaderRow(ctx, pretty(kind.name()),
                        CodexWidgets.Glyph.FISH, "Food", "Codex"));
                String stock;
                if (agg[0] > 0) {
                    stock = String.valueOf((int) agg[0]);
                } else {
                    stock = Units.gallons(agg[1]);
                }
                card.addView(CodexWidgets.sectionHeader(ctx, "In stock"));
                card.addView(CodexWidgets.keyNumber(ctx, stock, CodexTheme.STAT_FOOD));
                if (agg[0] > 0 && agg[1] > 0) {
                    card.addView(kvLine(ctx, "Gallons", Units.gallons(agg[1])));
                }
                List<TextView> factChips = new ArrayList<>();
                Long exp = earliest.get(kind);
                if (exp != null) {
                    if (exp == Long.MAX_VALUE) {
                        factChips.add(CodexWidgets.chip(ctx, "Does not spoil"));
                    } else {
                        factChips.add(CodexWidgets.chip(ctx,
                                "Spoils " + daysLeft(sim.elapsedMinutes, exp)));
                    }
                }
                int itemCount = 0;
                for (FoodItem food : sim.island.foodStores) {
                    if (food.kind == kind && !food.isSpoiled(sim.elapsedMinutes)) {
                        itemCount++;
                    }
                }
                factChips.add(CodexWidgets.chip(ctx,
                        itemCount + (itemCount == 1 ? " item" : " items")));
                addChipsRow(ctx, card, factChips);
                for (FoodItem food : sim.island.foodStores) {
                    if (food.kind != kind || food.isSpoiled(sim.elapsedMinutes)) {
                        continue;
                    }
                    card.addView(smallText(ctx, "• " + foodItemLine(food)));
                }
                content.addView(card);
            }
            content.addView(smallText(ctx,
                    "Spoiled food is thrown out every hour. Fish keeps 1 day raw, "
                    + "2 days cooked; fruit keeps 3 days."));
            List<String> cats = new ArrayList<>();
            for (Types.FoodKind kind : kinds) {
                if (cats.size() >= 3) {
                    break;
                }
                cats.add(pretty(kind.name()));
            }
            if (cats.isEmpty()) {
                cats.add("Raft");
                cats.add("Book");
            }
            categoriesFooter(nav, ctx, content, cats);
        }
        List<Object> targets = new ArrayList<>();
        targets.add(sim.island);
        for (FoodItem food : sim.island.foodStores) {
            targets.add(food);
        }
        CodexEntity.allData(nav, content, "All data", targets.toArray());
    }

    /** One stored item, in plain words: meals/litres, source, state, place, mould. */
    private static String foodItemLine(FoodItem food) {
        List<String> bits = new ArrayList<>();
        if (food.meals > 0) {
            bits.add(String.valueOf((int) food.meals) + " meals");
        }
        if (food.litres > 0) {
            bits.add(Units.gallons(food.litres));
        }
        if (food.source != null && !food.source.isEmpty()) {
            bits.add("from " + food.source);
        }
        if (food.boiled) {
            bits.add("boiled");
        }
        if (food.dried) {
            bits.add("dried");
        }
        if (food.salted) {
            bits.add("salted");
        }
        if (food.smoked) {
            bits.add("smoked");
        }
        if (food.cached) {
            bits.add("cached");
        }
        if (food.place != null && food.place != Types.Place.BEACH) {
            bits.add("cached at the " + pretty(food.place.name()).toLowerCase(Locale.US));
        }
        int mouldStage = food.mouldStageNow();
        if (mouldStage > 0) {
            bits.add(mouldWord(mouldStage));
        }
        if (bits.isEmpty()) {
            return pretty(food.kind.name());
        }
        return joinBits(bits);
    }

    private static String mouldWord(int stage) {
        switch (stage) {
            case 1:
                return "turning";
            case 2:
                return "mouldy";
            case 3:
                return "rotten";
            default:
                return "fresh";
        }
    }

    private static String joinBits(List<String> bits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bits.size(); i++) {
            if (i > 0) {
                sb.append(" · ");
            }
            sb.append(bits.get(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------- camp

    /**
     * Camp entry (spec: {@code MainActivity.renderCamp}, inventory rows
     * 197–208). The camp has no doc screen of its own (inventory flag
     * C-8); it lives here as a Codex entry and as an Island-sheet
     * section owned by the Island worker. Key number: population alive.
     * Every section the spec shows is kept, in the spec's order.
     */
    public static void renderCamp(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        final Island island = sim.island;
        addHeader(nav, sim, content, "The camp");
        addKeyNumber(ctx, content, "Alive", String.valueOf(sim.aliveCount()),
                CodexTheme.STAT_HEALTH);
        List<TextView> chips = new ArrayList<>();
        chips.add(CodexWidgets.statChip(ctx, "Structures",
                String.valueOf(island.structures.size()), CodexTheme.TEXT_PRIMARY, null));
        chips.add(CodexWidgets.statChip(ctx, "Tools",
                String.valueOf(island.tools.size()), CodexTheme.TEXT_PRIMARY, null));
        chips.add(CodexWidgets.statChip(ctx, "Meals",
                String.valueOf((int) island.totalMeals(sim.elapsedMinutes)),
                CodexTheme.STAT_FOOD, null));
        chips.add(CodexWidgets.chip(ctx, island.fireLit ? "Fire: Lit" : "Fire: Out"));
        addChipsRow(ctx, content, chips);

        content.addView(CodexWidgets.sectionHeader(ctx, "Structures"));
        if (island.structures.isEmpty()) {
            content.addView(bodyText(ctx, "Nothing built yet — no shelter, no fire pit."));
        }
        for (final Structure s : island.structures) {
            LinearLayout card = CodexWidgets.entryCard(ctx);
            Bitmap structBmp = null;
            try {
                structBmp = nav.thingImage(pretty(s.type.name()));
            } catch (Exception ignored) {
                // No image — a text-only card, exactly as before.
            }
            if (structBmp != null) {
                card.addView(pictureView(ctx, structBmp));
            }
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(matchWrap());
            row.addView(headingText(ctx, pretty(s.type.name())));
            row.addView(bodyText(ctx, " at "));
            row.addView(nav.placeLink(s.place));
            card.addView(row);
            int conditionColor = s.condition >= 60 ? CodexTheme.STAT_HEALTH
                    : s.condition >= 35 ? CodexTheme.STAT_FOOD : CodexTheme.STAT_DANGER;
            card.addView(CodexWidgets.statChip(ctx, "Condition",
                    (int) s.condition + "%", conditionColor, null));
            card.addView(CodexWidgets.vitalsBar(ctx, (int) s.condition, conditionColor));
            if (s.ownerId >= 0) {
                Person owner = sim.getPerson(s.ownerId);
                card.addView(smallText(ctx,
                        "Owned by " + (owner == null ? "someone" : owner.firstName) + "."));
            }
            card.addView(smallText(ctx, "Built day " + dayOf(s.builtMinute)
                    + (s.description != null && !s.description.isEmpty()
                            ? " — " + s.description : "")));
            content.addView(card);
        }

        if (!sim.faithArt.sacredPlaces.isEmpty()) {
            content.addView(CodexWidgets.sectionHeader(ctx, "Sacred places"));
            LinearLayout sacredCard = CodexWidgets.entryCard(ctx);
            for (Map.Entry<String, String> e : sim.faithArt.sacredPlaces.entrySet()) {
                Types.Place sacredPlace;
                try {
                    sacredPlace = Types.Place.valueOf(e.getKey());
                } catch (Exception ignored) {
                    continue;
                }
                StringBuilder line = new StringBuilder();
                line.append(pretty(sacredPlace.name())).append(" — ")
                        .append(e.getValue()).append(".");
                Structure shrine = sim.faithArt.shrineAt(sim, sacredPlace);
                if (shrine != null && shrine.description != null
                        && !shrine.description.isEmpty()) {
                    line.append(" ").append(Character.toUpperCase(
                            shrine.description.charAt(0)))
                            .append(shrine.description.substring(1)).append(".");
                }
                sacredCard.addView(bodyText(ctx, line.toString()));
            }
            if (sim.faithArt.shrinesBuilt > 0) {
                sacredCard.addView(smallText(ctx,
                        sim.faithArt.shrinesBuilt
                                + (sim.faithArt.shrinesBuilt == 1 ? " shrine" : " shrines")
                                + " built, tended " + sim.faithArt.shrinesTended
                                + (sim.faithArt.shrinesTended == 1 ? " time." : " times.")));
            }
            content.addView(sacredCard);
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "Leaving the island"));
        content.addView(bodyText(ctx, Escape.escapeSummary(sim) + "."));
        content.addView(nav.link("Open the escape page — raft, signal fire, SOS, sightings",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_ESCAPE, 0);
                    }
                }));

        content.addView(CodexWidgets.sectionHeader(ctx, "What they know"));
        content.addView(bodyText(ctx, sim.knowledge.knowledgeSummary(sim)));
        content.addView(nav.link("Open the knowledge page — crafts, knowers, books",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_KNOWLEDGE, 0);
                    }
                }));

        content.addView(CodexWidgets.sectionHeader(ctx, "The camp's ways"));
        LinearLayout ways = CodexWidgets.entryCard(ctx);
        Customs customs = sim.customs;
        String customsLine = customsSummary(sim);
        ways.addView(bodyText(ctx, customsLine == null
                ? "No weddings, trials or councils yet — the camp is still finding its ways."
                : customsLine));
        if (customs.willsMade > 0) {
            ways.addView(bodyText(ctx, customs.willsMade + " will(s) made."));
        }
        if (customs.hoardsFound > 0) {
            ways.addView(bodyText(ctx, customs.hoardsFound + " hoard(s) found."));
        }
        if (customs.debtsRepaid > 0) {
            ways.addView(bodyText(ctx, customs.debtsRepaid + " debt(s) repaid."));
        }
        for (Customs.Trial trial : customs.trialRecord()) {
            Person accused = sim.getPerson(trial.accusedId);
            ways.addView(bodyText(ctx, "Trial: "
                    + (accused == null ? "someone" : accused.firstName)
                    + " — " + trial.charge + " (" + trial.verdict + ")."));
        }
        content.addView(ways);

        content.addView(CodexWidgets.sectionHeader(ctx, "The small world"));
        LinearLayout smallWorldCard = CodexWidgets.entryCard(ctx);
        smallWorldCard.addView(bodyText(ctx, sim.smallWorld.summary(sim)));
        smallWorldCard.addView(bodyText(ctx, sim.forest.summary()));
        content.addView(smallWorldCard);

        content.addView(CodexWidgets.sectionHeader(ctx, "Making a living"));
        LinearLayout living = CodexWidgets.entryCard(ctx);
        for (String line : sim.livelihood.campLines(sim)) {
            living.addView(bodyText(ctx, line));
        }
        content.addView(living);

        content.addView(CodexWidgets.sectionHeader(ctx, "Tools"));
        content.addView(bodyText(ctx, ToolWear.describeTools(sim) + "."));
        if (island.tools.isEmpty()) {
            content.addView(bodyText(ctx, "No tools yet."));
        }
        for (int i = 0; i < island.tools.size(); i++) {
            final int toolIndex = i;
            final Tool tool = island.tools.get(i);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(matchWrap());
            row.addView(nav.link(pretty(tool.type.name()),
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            nav.go(CodexNav.PAGE_TOOL, toolIndex);
                        }
                    }));
            String owner;
            if (tool.ownerId >= 0) {
                Person o = sim.getPerson(tool.ownerId);
                owner = o == null ? " · owned" : " · owned by " + o.firstName;
            } else {
                owner = " · shared";
            }
            String lent = "";
            if (tool.lentToId >= 0) {
                Person lentTo = sim.getPerson(tool.lentToId);
                lent = " · lent to " + (lentTo == null ? "someone" : lentTo.firstName)
                        + " until day " + dayOf(tool.lentUntilMinute);
            }
            String taken = tool.takenFromId >= 0 ? " · taken without asking" : "";
            row.addView(bodyText(ctx, " — condition " + (int) tool.condition + "%"
                    + owner + lent + taken));
            content.addView(row);
        }

        content.addView(CodexWidgets.sectionHeader(ctx, "Food & water"));
        content.addView(bodyText(ctx, FoodLocation.summary(sim)));
        content.addView(bodyText(ctx, "Salt in store: "
                + Units.pounds(sim.salt.saltKg) + "."));
        content.addView(nav.link(
                (int) island.totalMeals(sim.elapsedMinutes) + " meals · "
                        + Units.gallons(island.storedWaterLitres(sim.elapsedMinutes))
                        + " — open food stores",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.go(CodexNav.PAGE_FOOD, 0);
                    }
                }));

        content.addView(CodexWidgets.sectionHeader(ctx, "Wildlife"));
        List<CodexWidgets.InfoRow> wildlifeRows = new ArrayList<>();
        for (Types.Wildlife w : Types.Wildlife.values()) {
            wildlifeRows.add(new CodexWidgets.InfoRow(pretty(w.name()),
                    String.valueOf((int) island.wildlife(w))));
        }
        content.addView(CodexWidgets.infobox(ctx, wildlifeRows));

        content.addView(CodexWidgets.sectionHeader(ctx, "Graves"));
        if (sim.decomposition.graves.isEmpty()) {
            content.addView(bodyText(ctx, "No graves yet."));
        } else {
            LinearLayout graves = CodexWidgets.entryCard(ctx);
            for (Decomposition.Grave grave : sim.decomposition.graves) {
                graves.addView(bodyText(ctx, Decomposition.graveDescription(sim, grave)));
            }
            content.addView(graves);
        }

        List<String> cats = new ArrayList<>();
        if (!island.structures.isEmpty()) {
            cats.add(pretty(island.structures.get(0).type.name()));
        }
        cats.add("Raft");
        cats.add("Book");
        categoriesFooter(nav, ctx, content, cats);
        CodexEntity.allData(nav, content, "All data",
                sim.island, sim.customs, sim.faithArt, sim.decomposition, sim.salt);
    }

    /** The camp's ways, one line — weddings, trials, exiles, councils, trades, rationing, leader. */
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
        sb.append(bits.isEmpty() ? "no weddings, trials or councils yet" : joinBits(bits, ", "));
        if (leader != null) {
            sb.append(". ").append(leader.firstName).append(" leads the council.");
        }
        sb.append(".");
        return sb.toString();
    }

    private static String joinBits(List<String> bits, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bits.size(); i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(bits.get(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ shared help

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private static TextView titleText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.title(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static TextView headingText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.heading(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_PRIMARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static TextView smallText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TOOLTIP);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    /** Key/value line inside a card (label muted, value primary). */
    private static LinearLayout kvLine(Context ctx, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(matchWrap());
        TextView key = bodyText(ctx, label);
        key.setTextColor(CodexTheme.TEXT_MUTED);
        key.setLayoutParams(weighted());
        row.addView(key);
        TextView val = bodyText(ctx, value);
        val.setLayoutParams(weighted());
        row.addView(val);
        return row;
    }

    /** Entry header (doc 9.1): serif title + island-clock date line. */
    private static void addHeader(CodexNav nav, Sim sim, LinearLayout content, String title) {
        Context ctx = nav.context();
        content.addView(titleText(ctx, title));
        content.addView(smallText(ctx, fmtIslandTime(sim)));
    }

    /** Mockup entry header: amber icon tile + serif title + category
     *  chips in a column beside the tile (doc 9.1 header, mockup
     *  layout). Used by tool entries and food-kind cards. */
    private static LinearLayout entryHeaderRow(Context ctx, String title,
            CodexWidgets.Glyph glyph, String... chips) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setLayoutParams(matchWrap());
        LinearLayout tile = CodexWidgets.iconTile(ctx, glyph, CodexTheme.ACCENT_EMBER);
        int tileSize = CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_32);
        LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(tileSize, tileSize);
        tileParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        tile.setLayoutParams(tileParams);
        row.addView(tile);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(weighted());
        col.addView(titleText(ctx, title));
        LinearLayout chipRow = new LinearLayout(ctx);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        for (String c : chips) {
            TextView chip = CodexWidgets.chip(ctx, c);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            chipParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chipParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            chip.setLayoutParams(chipParams);
            chipRow.addView(chip);
        }
        col.addView(chipRow);
        row.addView(col);
        return row;
    }

    /** Condition label from the same thresholds as the key-number
     *  colour (60/35): "Sound" / "Worn" / "Needs repair". */
    private static String conditionBand(double condition) {
        if (condition >= 60) {
            return "Sound";
        }
        if (condition >= 35) {
            return "Worn";
        }
        return "Needs repair";
    }

    /** Key number (doc 9.1/9.2): caps label + display-mono value. */
    private static void addKeyNumber(Context ctx, LinearLayout content,
            String label, String value, int color) {
        content.addView(CodexWidgets.sectionHeader(ctx, label));
        content.addView(CodexWidgets.keyNumber(ctx, value, color));
    }

    /** One horizontal row of chips (up to 4, per doc 9.1). Wrapping, not
     *  a plain horizontal LinearLayout: overflowing chips used to measure
     *  AT_MOST and ellipsize. The row is MATCH_PARENT wide (matchWrap)
     *  so the wrap has an exact limit. */
    private static void addChipsRow(Context ctx, LinearLayout content, List<TextView> chips) {
        CodexWidgets.ChipFlowRow row = new CodexWidgets.ChipFlowRow(ctx,
                CodexTheme.dp(ctx, CodexTheme.SPACE_8));
        LinearLayout.LayoutParams rowParams = matchWrap();
        rowParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        row.setLayoutParams(rowParams);
        for (TextView chip : chips) {
            row.addView(chip);
        }
        content.addView(row);
    }

    /** Categories footer: the spec's footer terms as chips that open
     *  the Search tab with the term prefilled. */
    private static void categoriesFooter(final CodexNav nav, Context ctx,
            LinearLayout content, List<String> cats) {
        if (!CodexEntity.showRaw) return;
        content.addView(CodexWidgets.sectionHeader(ctx, "Categories"));
        List<TextView> chips = new ArrayList<>();
        for (final String cat : cats) {
            chips.add(CodexWidgets.chip(ctx, cat, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    nav.searchFor(cat);
                }
            }));
        }
        addChipsRow(ctx, content, chips);
    }

    /** Picture, shown only when the bitmap exists (missing → skipped). */
    private static ImageView pictureView(Context ctx, Bitmap bitmap) {
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bitmap);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setAdjustViewBounds(true);
        iv.setLayoutParams(matchWrap());
        return iv;
    }

    /** One living person, right now: name link — activity at place link. */
    private static void personActivityRow(CodexNav nav, Sim sim, LinearLayout content,
            final Person p) {
        Context ctx = nav.context();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(matchWrap());
        row.addView(nav.personLink(p));
        String detail = p.activityDetail != null && !p.activityDetail.isEmpty()
                ? p.activityDetail
                : pretty(p.activity.name()).toLowerCase(Locale.US);
        if (detail.endsWith(".")) {
            detail = detail.substring(0, detail.length() - 1);
        }
        TextView mid = bodyText(ctx, " — " + detail + " at ");
        mid.setLayoutParams(weighted());
        row.addView(mid);
        row.addView(nav.placeLink(p.location));
        content.addView(row);
    }

    /**
     * Log entries, newest first, capped — the spec's {@code addLogRows}
     * in Codex form: time chip + journal line + type dot
     * ({@link CodexWidgets#logLine}), event thumbnails below their own entry's text,
     * thoughts/dreams/moral lines in the person's voice, the sleep-stint
     * visibility guard kept.
     */
    private static void logRows(CodexNav nav, Sim sim, LinearLayout content,
            List<EventLog.Entry> entries, int cap) {
        Context ctx = nav.context();
        int shown = 0;
        for (int i = entries.size() - 1; i >= 0 && shown < cap; i--) {
            EventLog.Entry e = entries.get(i);
            if (!Aliveness.isWakingEntryVisible(sim, e)) {
                continue;
            }
            shown++;
            Bitmap thumb = null;
            try {
                thumb = nav.eventImage(e);
            } catch (Exception ignored) {
                // No image — the line stays text-only, exactly as before.
            }
            String time = fmtSimMinute(sim, e.minute) + " · " + e.category;
            int color = typeColor(e.category);
            if ((EventLog.THOUGHT.equals(e.category) || EventLog.DREAM.equals(e.category)
                    || EventLog.MORAL.equals(e.category)) && e.personId >= 0) {
                final Person p = sim.getPerson(e.personId);
                if (p != null) {
                    String text;
                    if (EventLog.THOUGHT.equals(e.category)) {
                        text = p.firstName + " thinks: \"" + e.text + "\"";
                    } else if (EventLog.DREAM.equals(e.category)) {
                        text = p.firstName + " dreams: \"" + e.text + "\"";
                    } else {
                        text = p.firstName + " — " + e.text;
                    }
                    List<CodexWidgets.LogLink> links = new ArrayList<>();
                    links.add(new CodexWidgets.LogLink(p.firstName,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    nav.go(CodexNav.PAGE_PERSON, p.id);
                                }
                            }));
                    content.addView(CodexWidgets.logLine(ctx, time, text, color, links));
                } else {
                    content.addView(CodexWidgets.logLine(ctx, time,
                            e.text == null ? "" : e.text, color));
                }
            } else if (e.personId >= 0) {
                final Person p = sim.getPerson(e.personId);
                if (p != null) {
                    String text = e.text == null ? "" : e.text;
                    if (!text.startsWith(p.firstName)) {
                        text = p.firstName + " — " + text;
                    }
                    List<CodexWidgets.LogLink> links = new ArrayList<>();
                    links.add(new CodexWidgets.LogLink(p.firstName,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    nav.go(CodexNav.PAGE_PERSON, p.id);
                                }
                            }));
                    content.addView(CodexWidgets.logLine(ctx, time, text, color, links));
                } else {
                    content.addView(CodexWidgets.logLine(ctx, time,
                            e.text == null ? "" : e.text, color));
                }
            } else {
                content.addView(CodexWidgets.logLine(ctx, time,
                        e.text == null ? "" : e.text, color));
            }
            // v1.8.10: the illustration belongs to THIS entry, so it
            // renders BELOW its own text, never above it (see
            // CodexSurvivor.addLogRows — the same misread).
            if (thumb != null) {
                content.addView(pictureView(ctx, thumb));
            }
        }
        if (entries.size() > cap) {
            content.addView(smallText(ctx, "Showing the newest " + cap
                    + " of " + entries.size() + " entries."));
        }
    }

    /** Type dot colour for a log category (doc 9.3 meaning map). */
    private static int typeColor(String category) {
        if (EventLog.DEATH.equals(category) || EventLog.DEPARTURE.equals(category)) {
            return CodexTheme.STAT_DANGER;
        }
        if (EventLog.FOOD.equals(category)) {
            return CodexTheme.STAT_FOOD;
        }
        if (EventLog.WATER.equals(category) || EventLog.WEATHER.equals(category)) {
            return CodexTheme.STAT_WATER;
        }
        if (EventLog.MIND.equals(category) || EventLog.THOUGHT.equals(category)
                || EventLog.DREAM.equals(category) || EventLog.MORAL.equals(category)) {
            return CodexTheme.STAT_ENERGY;
        }
        if (EventLog.HEALTH.equals(category)) {
            return CodexTheme.STAT_HEALTH;
        }
        if (EventLog.DISCOVERY.equals(category) || EventLog.MILESTONE.equals(category)) {
            return CodexTheme.ACCENT_EMBER;
        }
        return CodexTheme.TEXT_MUTED;
    }

    // -------------------------------------------------------------- formatting

    /** "fishing" -&gt; "Fishing"; "FIRE_MAKING" -&gt; "Fire making". */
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

    /** Sim minute -&gt; 1-based day number. */
    private static int dayOf(long minute) {
        return (int) (minute / Sim.DAY_MINUTES + 1);
    }

    /** Island clock: "Day 4 · 2:30 PM (night)". */
    private static String fmtIslandTime(Sim sim) {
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
                + (sim.isNight() ? " (night)" : " (day)");
    }

    /** Sim minute -&gt; "Day 4, 2:30 PM". */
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

    /** Whole days between two sim minutes, for "expires in N days" text. */
    private static String daysLeft(long nowMinute, long expiryMinute) {
        if (expiryMinute == Long.MAX_VALUE) {
            return "does not spoil";
        }
        long left = expiryMinute - nowMinute;
        if (left <= 0) {
            return "spoiled";
        }
        long days = left / Sim.DAY_MINUTES;
        long hours = (left % Sim.DAY_MINUTES) / 60;
        if (days > 0) {
            return days + "d " + hours + "h left";
        }
        return hours + "h left";
    }

    // ------------------------------------------- place data (spec, verbatim)

    /** Static per-place prose from the spec method. */
    static String placeDescription(Types.Place place) {
        switch (place) {
            case BEACH:
                return "The long curve of sand where they woke up. Salvage from the wreck "
                        + "still washes in. Shellfish at low tide, crabs under the rocks, "
                        + "and the open sea in every direction.";
            case JUNGLE:
                return "Dense green behind the beach. Fruit trees, fibre plants and herbs "
                        + "— and things that rustle in the undergrowth. Nobody goes far in "
                        + "without a reason.";
            case STREAM:
                return "Fresh water running down from the hills. The group's lifeline for "
                        + "drinking and washing.";
            case SPRING:
                return "A clear pool where water bubbles up out of the rock. Cleaner and "
                        + "steadier than the stream.";
            case CAVE:
                return "A dry hollow in the rock — shelter from storms, and a cool dark "
                        + "place to keep food.";
            case HILLTOP:
                return "The high ground. From here you can see the whole island — and how "
                        + "alone they are.";
            case CLIFFS:
                return "Steep rock on the far side. Seabirds nest here; the drop is not "
                        + "forgiving.";
            case COVE:
                return "A hidden bite out of the coast, sheltered from the wind. Good "
                        + "fishing, if you know how.";
            case CRATER:
                return "Black obsidian rock, and the volcano's heart under it. The ground "
                        + "is warm here, and sometimes it trembles. The best stone on the "
                        + "island — and the most dangerous ground to stand on.";
            case FAR_BEACH:
                return "A second beach, on the far side of the island. Different tides, "
                        + "different shell beds, and turtles that come ashore to nest. "
                        + "A long walk from camp, and good fishing of its own.";
            case MANGROVE:
                return "A brackish lagoon where the sea and the land argue. Reeds for "
                        + "thatch, crabs in the mud — and mosquitoes thick enough to "
                        + "drive anyone back. The water here is never for drinking.";
            case VALLEY:
                return "Inland slopes, terraced by old water and old hands. The best "
                        + "ground on the island for growing things, if anyone ever tends "
                        + "it properly.";
            case OLD_SETTLEMENT:
                return "A village older than the wreck — fallen walls, cold hearths, "
                        + "and things the people who lived here left behind. Nobody knows "
                        + "what happened to them.";
            case FALLS:
                return "A waterfall, and the upper stream above it. Cold, clean water "
                        + "falling out of the hills — a second source, if the stream "
                        + "below ever fails.";
            case SIGNAL_POINT:
                return "The far headland, high above the sea. From here you can see a "
                        + "ship a long way off — the natural place for a signal fire, "
                        + "and the loneliest watch on the island.";
            case LAGOON:
                return "Flat, clear water behind the reef. When the sea is too rough to fish the open "
                        + "shore, the lagoon still gives.";
            case BAMBOO_GROVE:
                return "Bamboo as thick as a wrist. Once the camp knows the way here there is always "
                        + "something to cut and carry back for the woodpile.";
            case IRONWOOD_STAND:
                return "Old hardwood, too dense to float. Handles and shafts cut here last far longer "
                        + "than anything made from jungle wood.";
            case SWAMP:
                return "Black water, reeds and dead trees in the western lowlands. The worst mosquito "
                        + "ground on the island.";
            case LAKE:
                return "Fresh, still water in the hills, more than the camp could ever drink. A long "
                        + "day's walk from the beach, and the first place a grown colony sends people to live.";
            case HIGH_PEAK:
                return "The highest ground on the island, above the crater rim. On a clear day the "
                        + "whole coast is in sight, so whatever is still unfound gets found much sooner.";
            case NORTH_REEF:
                return "A wide reef flat on the north shore, dry at low tide. The richest fishing on "
                        + "the island, for anyone who sets out early enough.";
            case SEA_CAVES:
                return "Caves under the eastern cliffs, open only when the tide is out. The current "
                        + "sets in here, and more of what the sea brings gets found.";
            case ISLET:
                return "A scrap of sand and palms off the west coast. It can only be reached across "
                        + "the shallows when the sea is flat calm. Turtles nest here where nobody digs them up, "
                        + "so more of them come to the camp's beach each season.";
            case BIRD_ROCKS:
                return "Sea stacks off the north shore, white with seabirds. For a hundred days of the "
                        + "year there are eggs for anyone willing to make the climb.";
            case DEEP_JUNGLE:
                return "The forest's heart. Bigger fruit, thicker cover, more snakes — "
                        + "a foraging frontier for anyone skilled enough to work it, and "
                        + "a long way from camp.";
            default:
                return "";
        }
    }

    // v2.0 Phase 1: the static per-place resource list is retired —
    // renderPlace reads Island.placeResourcesAt(sim) instead. (The old
    // list is gone, not kept as a fallback, so the engine table is the
    // single source of truth for what a place holds.)
}

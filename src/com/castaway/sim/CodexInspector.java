package com.castaway.sim;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.castaway.sim.engine.Sim;

import java.util.Arrays;
import java.util.List;

/**
 * Castaway Codex Inspector panel (CODEX-DESIGN.md 8.6).
 *
 * <p>Hidden by default; opened only from Settings → "Developer
 * inspector" ({@link CodexChrome#showSettings}). Mono, dense, data
 * tables. Presentation only from {@link CodexWidgets} +
 * {@link CodexTheme}: no raw hex, font name or spacing value appears
 * here (sign-off checklist 8.8). Plain Java + framework Views only,
 * minSdk 26.
 *
 * <p>KEEP-EVERY-READOUT: every table is built with
 * {@link CodexEntity#fieldsOf}, which reflects every public field of
 * the target — including the inventory's "computed, display
 * unconfirmed" fields (docs/display-inventory.md section 3, B-1 to
 * B-6: {@code Sim.seed}, {@code startEpochMillis},
 * {@code loadedVersion}, the RNG streams, the per-subsystem counters
 * that no render path displays). Nothing is hand-picked, so no
 * readout can be silently dropped. The Sim-level table also recurses
 * one level into engine value objects, so subsystems not given their
 * own section below (sanitation, spoilage, erosion, decomposition,
 * wildlife, insects, forest, soil, salt, climate, customs, macro,
 * small world, slow sickness, escape, outside world, knowledge,
 * generations, ends of life, faction life, dark deeds, planning,
 * relationships, log, people, factions) are covered there too.
 *
 * <p>Read-only reflection: no RNG consumed, no sim state mutated.
 * Sim engine untouched.
 */
public final class CodexInspector {

    private CodexInspector() {}

    private static GradientDrawable pillDrawable(Context ctx, int fill,
            int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(CodexTheme.dp(ctx, radiusDp));
        if (strokeColor != 0) {
            d.setStroke(CodexTheme.dp(ctx, CodexTheme.STROKE_1), strokeColor);
        }
        return d;
    }

    /**
     * Opens the Inspector as a Dialog with mono dense data tables:
     * Sim-level fields ({@code CodexEntity.fieldsOf(sim)}), Island
     * fields, and one section per major subsystem present on the Sim
     * — water, disease, moon, tides, seasons, weather, ocean,
     * islandPast, livelihood, faithArt, nightSenses, loveGriefPower,
     * beyondIsland, greatWorks, play, mindDepths, skyTime, arrivals,
     * ecology, civilization — via {@code CodexEntity.fieldsOf} on
     * each non-null object. Civilization is included even though its
     * release gate is off ({@code Sim.V18_G1_CIVILIZATION = false},
     * inventory C-21): its engine state exists and ticks, and the
     * Inspector is where ungated state is visible.
     *
     * <p>Each table is capped at the CodexEntity 300-row truncation
     * (see the dialog subtitle); a section with no rows is omitted.
     * A null Sim shows an empty state instead of crashing.
     */
    public static void show(CodexNav nav, Sim sim) {
        final Context ctx = nav.context();
        final Dialog dialog = new Dialog(ctx);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(pillDrawable(ctx,
                    CodexTheme.BG_SURFACE, 0, CodexTheme.RADIUS_CARD));
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout sheet = CodexWidgets.sheet(ctx);
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Developer inspector"));

        TextView subtitle = new TextView(ctx);
        subtitle.setText("Mono dense data tables. Each table is capped at 300 rows — "
                + "the CodexEntity truncation. Read-only: nothing here changes the island.");
        CodexTheme.setFace(subtitle, CodexTheme.body(ctx));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        subtitle.setTextColor(CodexTheme.TEXT_SECONDARY);
        subtitle.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subtitleParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        subtitle.setLayoutParams(subtitleParams);
        sheet.addView(subtitle);

        if (sim == null) {
            TextView empty = new TextView(ctx);
            empty.setText("No island loaded yet.");
            CodexTheme.setFace(empty, CodexTheme.body(ctx));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            empty.setTextColor(CodexTheme.TEXT_MUTED);
            sheet.addView(empty);
            scroll.addView(sheet);
            dialog.setContentView(scroll);
            dialog.show();
            return;
        }

        addSection(sheet, ctx, "Sim", CodexEntity.fieldsOf(sim, "Sim"));
        addSection(sheet, ctx, "Island", CodexEntity.fieldsOf(sim.island, "Island"));
        addSection(sheet, ctx, "Water", CodexEntity.fieldsOf(sim.water, "WaterModel"));
        addSection(sheet, ctx, "Disease", CodexEntity.fieldsOf(sim.disease, "Disease"));
        addSection(sheet, ctx, "Moon", CodexEntity.fieldsOf(sim.moon, "Moon"));
        addSection(sheet, ctx, "Tides", CodexEntity.fieldsOf(sim.tides, "Tides"));
        addSection(sheet, ctx, "Seasons", CodexEntity.fieldsOf(sim.seasons, "Seasons"));
        addSection(sheet, ctx, "Weather", CodexEntity.fieldsOf(sim.weather, "WeatherSystems"));
        addSection(sheet, ctx, "Ocean", CodexEntity.fieldsOf(sim.ocean, "Ocean"));
        addSection(sheet, ctx, "Island past",
                CodexEntity.fieldsOf(sim.islandPast, "IslandPast"));
        addSection(sheet, ctx, "Livelihood",
                CodexEntity.fieldsOf(sim.livelihood, "Livelihood"));
        addSection(sheet, ctx, "Faith and art",
                CodexEntity.fieldsOf(sim.faithArt, "FaithArt"));
        addSection(sheet, ctx, "Night senses",
                CodexEntity.fieldsOf(sim.nightSenses, "NightSenses"));
        addSection(sheet, ctx, "Love, grief and power",
                CodexEntity.fieldsOf(sim.loveGriefPower, "LoveGriefPower"));
        addSection(sheet, ctx, "Beyond the island",
                CodexEntity.fieldsOf(sim.beyondIsland, "BeyondIsland"));
        addSection(sheet, ctx, "Great works",
                CodexEntity.fieldsOf(sim.greatWorks, "GreatWorks"));
        addSection(sheet, ctx, "Play", CodexEntity.fieldsOf(sim.play, "Play"));
        addSection(sheet, ctx, "Mind depths",
                CodexEntity.fieldsOf(sim.mindDepths, "MindDepths"));
        addSection(sheet, ctx, "Sky and deep time",
                CodexEntity.fieldsOf(sim.skyTime, "SkyTime"));
        addSection(sheet, ctx, "Arrivals",
                CodexEntity.fieldsOf(sim.arrivals, "Arrivals"));
        addSection(sheet, ctx, "Ecology",
                CodexEntity.fieldsOf(sim.ecology, "Ecology"));
        addSection(sheet, ctx, "Civilization",
                CodexEntity.fieldsOf(sim.civilization, "Civilization"));
        addSection(sheet, ctx, "The new people",
                CodexEntity.fieldsOf(sim.newPeople, "NewPeople"));
        addSection(sheet, ctx, "Invisible world",
                CodexEntity.fieldsOf(sim.invisibleWorld, "InvisibleWorld"));

        scroll.addView(sheet);
        dialog.setContentView(scroll);
        dialog.show();
    }

    /** One Inspector section: header + mono data table. Null targets
     *  produce no rows (fieldsOf handles null) and empty sections
     *  are omitted, so a subsystem that is absent simply has no
     *  section instead of an empty table. */
    private static void addSection(LinearLayout sheet, Context ctx,
            String title, List<List<String>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        sheet.addView(CodexWidgets.sectionHeader(ctx, title));
        sheet.addView(CodexWidgets.dataTable(ctx,
                Arrays.asList("Field", "Value"), rows));
    }
}

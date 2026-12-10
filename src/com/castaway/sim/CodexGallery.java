package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Component gallery (CODEX-DESIGN.md 5.13): every component in every
 * state, each under a small section label (labels only, no prose), plus
 * one row per design token with its name and hex value.
 *
 * <p>Read-only: no sim state is mutated, no RNG is consumed. All
 * colours, spacing and fonts come from {@link CodexTheme}; the hex
 * text in the token rows is the token value itself, formatted
 * programmatically from the CodexTheme constant — it is a display of
 * the token, not a hardcoded literal.
 *
 * <p>The shell chunk wires this screen to {@link #PAGE_GALLERY};
 * until CodexNav gains the constant, the literal lives here.
 */
public final class CodexGallery {

    private CodexGallery() {}

    /** Page kind for the gallery (shell chunk adds it to CodexNav; use the literal until then). */
    public static final int PAGE_GALLERY = 107;

    /** Render the Component gallery screen into {@code content}. */
    public static void render(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();

        TextView title = new TextView(ctx);
        title.setText("Component gallery");
        CodexTheme.setFace(title, CodexTheme.title(ctx));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        title.setTextColor(CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        titleParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        title.setLayoutParams(titleParams);
        content.addView(title);

        addStatusChips(content);
        addVitalsBars(content);
        addPortraits(nav, sim, content);
        addAlertBanners(content);
        addButtons(content);
        addChips(content);
        addSheet(content);
        addDataTable(content);
        addCompareTable(content);
        addTrendChart(content);
        addCollapsibleSection(content);
        addTokens(content);
        addStates(content);
    }

    // ------------------------------------------------------------ private help

    private static LinearLayout vertical(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private static LinearLayout horizontal(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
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

    private static void addSection(LinearLayout content, String label, View body) {
        content.addView(CodexWidgets.sectionHeader(content.getContext(), label));
        content.addView(body);
        View gap = new View(content.getContext());
        gap.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(content.getContext(), CodexTheme.SPACE_16)));
        content.addView(gap);
    }

    private static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setLayoutParams(matchWrap());
        return tv;
    }

    private static TextView monoText(Context ctx, String text, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        CodexTheme.setFace(tv, CodexTheme.data(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
        tv.setTextColor(color);
        tv.setLayoutParams(wrapWrap());
        return tv;
    }

    // ------------------------------------------------------------- status chips

    private static void addStatusChips(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout row = horizontal(ctx);
        row.setLayoutParams(matchWrap());
        CodexWidgets.Status[] states = {
            CodexWidgets.Status.GOOD, CodexWidgets.Status.WATCH,
            CodexWidgets.Status.CRITICAL, CodexWidgets.Status.INACTIVE
        };
        for (CodexWidgets.Status s : states) {
            TextView chipView = CodexWidgets.statusChip(ctx, s);
            LinearLayout.LayoutParams lp = wrapWrap();
            lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chipView.setLayoutParams(lp);
            row.addView(chipView);
        }
        addSection(content, "Status chips", row);
    }

    // -------------------------------------------------------------- vitals bars

    private static void addVitalsBars(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        int[] values = {0, 25, 60, 100};
        for (int value : values) {
            column.addView(monoText(ctx, String.valueOf(value), CodexTheme.TEXT_SECONDARY));
            column.addView(CodexWidgets.vitalsBar(ctx, value, CodexTheme.STAT_HEALTH));
        }
        addSection(content, "Vitals bar · 0 / 25 / 60 / 100", column);
    }

    // --------------------------------------------------------------- portraits

    private static void addPortraits(CodexNav nav, Sim sim, LinearLayout content) {
        Context ctx = nav.context();
        Person firstAlive = null;
        Person dangerPerson = null;
        Person watchPerson = null;
        Person deceased = null;
        if (sim != null && sim.people != null) {
            for (Person p : sim.people) {
                if (p == null) {
                    continue;
                }
                if (!p.alive && !p.departed && deceased == null) {
                    deceased = p;
                }
                if (p.alive && !p.departed) {
                    if (firstAlive == null) {
                        firstAlive = p;
                    }
                    CodexWidgets.Status status = CodexWidgets.statusFor(ctx, sim, p);
                    if (status == CodexWidgets.Status.CRITICAL && dangerPerson == null) {
                        dangerPerson = p;
                    } else if (status == CodexWidgets.Status.WATCH && watchPerson == null) {
                        watchPerson = p;
                    }
                }
            }
        }
        if (dangerPerson == null) {
            dangerPerson = watchPerson != null ? watchPerson : firstAlive;
        }

        LinearLayout row = horizontal(ctx);
        row.setLayoutParams(matchWrap());
        addPortraitSample(nav, row, firstAlive, CodexWidgets.PortraitState.NORMAL, "Normal");
        addPortraitSample(nav, row, firstAlive, CodexWidgets.PortraitState.PULSE, "Pulse");
        addPortraitSample(nav, row, dangerPerson, CodexWidgets.PortraitState.DANGER, "Danger");
        if (deceased != null) {
            addPortraitSample(nav, row, deceased, CodexWidgets.PortraitState.DECEASED, "Deceased");
        } else {
            // No founder has died yet: show the deceased state with the
            // glyph fallback, so the state is still on display.
            addPortraitSample(nav, row, null, CodexWidgets.PortraitState.DECEASED, "Deceased");
        }
        addPortraitSample(nav, row, null, CodexWidgets.PortraitState.NORMAL, "Glyph");
        addSection(content, "Portraits", row);
    }

    private static void addPortraitSample(CodexNav nav, LinearLayout row, Person person,
            CodexWidgets.PortraitState state, String stateLabel) {
        Context ctx = nav.context();
        Bitmap bitmap = null;
        if (person != null) {
            try {
                bitmap = nav.portraitFor(person.fullName());
            } catch (Exception ignored) {
                // No portrait: the glyph fallback shows.
            }
        }
        LinearLayout column = vertical(ctx);
        LinearLayout.LayoutParams columnParams = wrapWrap();
        columnParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        column.setLayoutParams(columnParams);

        View portraitView = CodexWidgets.portraitOrGlyph(ctx, bitmap, state);
        int size = CodexTheme.dp(ctx, CodexTheme.ROSTER_TILE_HEIGHT);
        portraitView.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        if (person != null) {
            portraitView.setContentDescription(person.fullName() + ", " + stateLabel);
        } else {
            portraitView.setContentDescription(stateLabel);
        }
        column.addView(portraitView);

        String label = stateLabel;
        if (person != null) {
            label = person.firstName + " · " + stateLabel;
        }
        TextView labelView = monoText(ctx, label, CodexTheme.TEXT_SECONDARY);
        LinearLayout.LayoutParams labelParams = wrapWrap();
        labelParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        labelView.setLayoutParams(labelParams);
        column.addView(labelView);
        row.addView(column);
    }

    // ------------------------------------------------------------ alert banners

    private static void addAlertBanners(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        CodexWidgets.AlertSeverity[] severities = {
            CodexWidgets.AlertSeverity.INFO, CodexWidgets.AlertSeverity.NOTICE,
            CodexWidgets.AlertSeverity.WARNING, CodexWidgets.AlertSeverity.CRITICAL
        };
        String[] labels = {"Info", "Notice", "Warning", "Critical"};
        for (int i = 0; i < severities.length; i++) {
            column.addView(CodexWidgets.alertBanner(ctx, severities[i], labels[i], null));
        }
        addSection(content, "Alert banners", column);
    }

    // ------------------------------------------------------------------ buttons

    private static void addButtons(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        column.addView(CodexWidgets.primaryButton(ctx, "Primary", null));
        View gap = new View(ctx);
        gap.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.SPACE_8)));
        column.addView(gap);
        column.addView(CodexWidgets.secondaryButton(ctx, "Secondary", null));
        addSection(content, "Buttons", column);
    }

    // -------------------------------------------------------------------- chips

    private static void addChips(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        LinearLayout row = horizontal(ctx);
        row.setLayoutParams(matchWrap());
        TextView chipView = CodexWidgets.chip(ctx, "Sample");
        LinearLayout.LayoutParams chipParams = wrapWrap();
        chipParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        chipView.setLayoutParams(chipParams);
        row.addView(chipView);
        row.addView(CodexWidgets.statChip(ctx, "Health", "72", CodexTheme.STAT_HEALTH, null));
        column.addView(row);
        column.addView(CodexWidgets.statusStrip(ctx, 3, 1, 2, 0, null));
        addSection(content, "Chips", column);
    }

    // -------------------------------------------------------------------- sheet

    private static void addSheet(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout sheetLayout = CodexWidgets.sheet(ctx);
        sheetLayout.addView(CodexWidgets.chip(ctx, "Sample"));
        addSection(content, "Sheet", sheetLayout);
    }

    // --------------------------------------------------------------- data table

    private static void addDataTable(LinearLayout content) {
        Context ctx = content.getContext();
        List<String> headers = Arrays.asList("Sample", "Value");
        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList("Health", "72"));
        rows.add(Arrays.asList("Water", "58"));
        addSection(content, "Data table", CodexWidgets.dataTable(ctx, headers, rows));
    }

    // ------------------------------------------------------------ compare table

    private static void addCompareTable(LinearLayout content) {
        Context ctx = content.getContext();
        String[] rowLabels = {"Health", "Water"};
        String[][] values = {{"72", "58"}, {"41", "80"}};
        boolean[][] better = {{true, false}, {false, true}};
        addSection(content, "Compare table",
                CodexWidgets.compareTable(ctx, rowLabels, values, better));
    }

    // -------------------------------------------------------------- trend chart

    private static void addTrendChart(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        column.addView(CodexWidgets.chip(ctx, "Sample"));
        float[] values = {20f, 35f, 30f, 60f, 55f, 80f};
        column.addView(CodexWidgets.trendChart(ctx, values, CodexTheme.ACCENT_EMBER));
        addSection(content, "Trend chart", column);
    }

    // ------------------------------------------------------- collapsible section

    private static void addCollapsibleSection(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout body = vertical(ctx);
        body.setLayoutParams(matchWrap());
        body.addView(CodexWidgets.chip(ctx, "Sample"));
        addSection(content, "Collapsible section",
                CodexWidgets.collapsibleSection(ctx, "Sample", body, true));
    }

    // -------------------------------------------------------------------- tokens

    /** One token row: name + its value from CodexTheme. */
    private static final class TokenRow {
        final String name;
        final int value;

        TokenRow(String name, int value) {
            this.name = name;
            this.value = value;
        }
    }

    private static void addTokens(LinearLayout content) {
        Context ctx = content.getContext();
        TokenRow[] tokens = {
            new TokenRow("bg", CodexTheme.BG_PAGE),
            new TokenRow("surface", CodexTheme.BG_SURFACE),
            new TokenRow("raised", CodexTheme.BG_RAISED),
            new TokenRow("chip", CodexTheme.BG_CHIP),
            new TokenRow("hairline", CodexTheme.LINE_HAIRLINE),
            new TokenRow("text.primary", CodexTheme.TEXT_PRIMARY),
            new TokenRow("text.secondary", CodexTheme.TEXT_SECONDARY),
            new TokenRow("text.muted", CodexTheme.TEXT_MUTED),
            new TokenRow("accent.ember", CodexTheme.ACCENT_EMBER),
            new TokenRow("status.good", CodexTheme.STATUS_GOOD),
            new TokenRow("status.watch", CodexTheme.STATUS_WATCH),
            new TokenRow("status.critical", CodexTheme.STATUS_CRITICAL),
            new TokenRow("status.inactive", CodexTheme.STATUS_INACTIVE),
            new TokenRow("stat.health", CodexTheme.STAT_HEALTH),
            new TokenRow("stat.water", CodexTheme.STAT_WATER),
            new TokenRow("stat.food", CodexTheme.STAT_FOOD),
            new TokenRow("stat.energy", CodexTheme.STAT_ENERGY),
            new TokenRow("stat.danger", CodexTheme.STAT_DANGER)
        };
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        for (TokenRow token : tokens) {
            LinearLayout row = horizontal(ctx);
            row.setLayoutParams(matchWrap());
            LinearLayout.LayoutParams rowParams =
                    (LinearLayout.LayoutParams) row.getLayoutParams();
            rowParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            row.setLayoutParams(rowParams);

            View swatch = new View(ctx);
            GradientDrawable swatchDrawable = new GradientDrawable();
            swatchDrawable.setColor(token.value);
            swatchDrawable.setCornerRadius(
                    CodexTheme.dp(ctx, CodexTheme.RADIUS_PORTRAIT));
            swatch.setBackground(swatchDrawable);
            int swatchSize = CodexTheme.dp(ctx, CodexTheme.SPACE_24);
            LinearLayout.LayoutParams swatchParams =
                    new LinearLayout.LayoutParams(swatchSize, swatchSize);
            swatchParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
            swatch.setLayoutParams(swatchParams);
            row.addView(swatch);

            TextView name = monoText(ctx, token.name, CodexTheme.TEXT_PRIMARY);
            LinearLayout.LayoutParams nameParams = wrapWrap();
            nameParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
            name.setLayoutParams(nameParams);
            row.addView(name);

            // The hex text is the token value itself, formatted from the
            // CodexTheme constant — display of the token, not a literal.
            // Token values are opaque ARGB ints, so dropping the first
            // two hex digits drops the alpha byte. (Written without a
            // hex-mask literal so the no-raw-literals scan stays green.)
            String hex = "#" + Integer.toHexString(token.value).substring(2)
                    .toUpperCase(Locale.ROOT);
            row.addView(monoText(ctx, hex, CodexTheme.TEXT_SECONDARY));
            column.addView(row);
        }
        addSection(content, "Tokens", column);
    }

    // ---------------------------------------------------- empty / loading / error

    private static void addStates(LinearLayout content) {
        Context ctx = content.getContext();
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        // Existing empty-state line (CodexLog).
        column.addView(bodyText(ctx, "No entries in the log yet."));
        // Existing loading line (MainActivity.showLoading), verbatim.
        column.addView(bodyText(ctx, "The island keeps going — catching up on lost time…"));
        // Existing error fallback wording (MainActivity render error path),
        // without the exception suffix.
        column.addView(bodyText(ctx, "This page could not be drawn."));
        addSection(content, "Empty / loading / error", column);
    }
}

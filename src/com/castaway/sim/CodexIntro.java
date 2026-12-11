package com.castaway.sim;

import android.app.AlertDialog;
import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Sim;

import java.util.Arrays;
import java.util.List;

/**
 * First run (CODEX-DESIGN.md 5.11): a 3-screen skippable intro Dialog.
 * Screens advance on tap of "Next"; "Skip" is on every screen.
 * Finishing (Done on screen 3) or skipping sets the intro-seen flag
 * via {@link CodexPrefs#setIntroSeen}, so the intro never shows again
 * unless Settings clears the flag ("Show me around again").
 *
 * <p>Screen 1 reuses the About text verbatim. Screen 2 is the mockup
 * 02 copy: the four status chips with their words. Screen 3 is the
 * coach content in static form — true anchored coach-mark overlays
 * are NOT built (no anchor mechanism exists in this UI); see the
 * v1.8.11 J5 report for the recorded deviation.
 *
 * <p>Read-only: no sim state is mutated, no RNG is consumed. All
 * colours, spacing and fonts come from {@link CodexTheme}.
 */
public final class CodexIntro {

    private CodexIntro() {}

    private static final int SCREEN_COUNT = 1;

    /** About text, verbatim (MainActivity.showAboutDialog). */
    private static final String ABOUT_TEXT =
            "Ten people are stranded on an island, and they live their lives "
            + "whether you are watching or not. A day for you is a day for them, "
            + "and you can speed that up under More. Tap anyone to see how they are doing.";

    /** Show the intro. Callers (the shell chunk) show it when the
     *  intro has not been seen yet. */
    public static void show(final CodexNav nav, Sim sim) {
        final Context ctx = nav.context();
        final LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = CodexTheme.dp(ctx, CodexTheme.SCREEN_PADDING);
        container.setPadding(padding, padding, padding, padding);

        final AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setView(container)
                .setCancelable(true)
                .create();

        renderScreen(nav, container, dialog, 0);
        dialog.show();
    }

    private static void renderScreen(final CodexNav nav, final LinearLayout container,
            final AlertDialog dialog, final int index) {
        final Context ctx = nav.context();
        container.removeAllViews();

        switch (index) {
            case 0:
                addScreenTitle(ctx, container, "Castaway", index);
                addBody(ctx, container, ABOUT_TEXT);
                break;
            case 1:
                addScreenTitle(ctx, container, "Four states tell you everything", index);
                addBody(ctx, container, "Only problems get colour. Calm means fine.");
                LinearLayout chips = new LinearLayout(ctx);
                chips.setOrientation(LinearLayout.VERTICAL);
                chips.setGravity(Gravity.CENTER_HORIZONTAL);
                chips.setLayoutParams(matchWrap());
                CodexWidgets.Status[] states = {
                    CodexWidgets.Status.GOOD, CodexWidgets.Status.WATCH,
                    CodexWidgets.Status.CRITICAL, CodexWidgets.Status.INACTIVE
                };
                for (CodexWidgets.Status s : states) {
                    LinearLayout chipRow = new LinearLayout(ctx);
                    chipRow.setOrientation(LinearLayout.HORIZONTAL);
                    chipRow.setGravity(Gravity.CENTER_HORIZONTAL);
                    LinearLayout.LayoutParams rowParams = matchWrap();
                    rowParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
                    chipRow.setLayoutParams(rowParams);
                    chipRow.addView(CodexWidgets.statusChip(ctx, s));
                    chips.addView(chipRow);
                }
                container.addView(chips);
                break;
            case 2:
            default:
                addScreenTitle(ctx, container, "Where things live", index);
                List<CodexWidgets.InfoRow> rows = Arrays.asList(
                        new CodexWidgets.InfoRow("Island", "today"),
                        new CodexWidgets.InfoRow("Survivors", "people"),
                        new CodexWidgets.InfoRow("Log", "history"),
                        new CodexWidgets.InfoRow("Codex", "the wiki"),
                        new CodexWidgets.InfoRow("Search", "find anything"));
                container.addView(CodexWidgets.infobox(ctx, rows));
                break;
        }

        container.addView(dotsRow(ctx, index));

        boolean last = index >= SCREEN_COUNT - 1;
        TextView next = CodexWidgets.primaryButton(ctx, last ? "Done" : "Next",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (last) {
                            finish(nav, dialog);
                        } else {
                            renderScreen(nav, container, dialog, index + 1);
                        }
                    }
                });
        LinearLayout.LayoutParams nextParams = matchWrap();
        nextParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        next.setLayoutParams(nextParams);
        container.addView(next);

        TextView skip = new TextView(ctx);
        skip.setText("Skip");
        CodexTheme.setFace(skip, CodexTheme.body(ctx));
        skip.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        skip.setTextColor(CodexTheme.TEXT_SECONDARY);
        skip.setGravity(Gravity.CENTER);
        skip.setClickable(true);
        skip.setFocusable(true);
        skip.setMinHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        LinearLayout.LayoutParams skipParams = matchWrap();
        skipParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        skip.setLayoutParams(skipParams);
        skip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish(nav, dialog);
            }
        });
        container.addView(skip);
    }

    private static void finish(CodexNav nav, AlertDialog dialog) {
        CodexPrefs.setIntroSeen(nav.context(), true);
        dialog.dismiss();
    }

    private static void addScreenTitle(Context ctx, LinearLayout container,
            String title, int index) {
        TextView count = new TextView(ctx);
        count.setText((index + 1) + " of " + SCREEN_COUNT);
        CodexTheme.setFace(count, CodexTheme.data(ctx));
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        count.setTextColor(CodexTheme.TEXT_MUTED);
        count.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams countParams = matchWrap();
        countParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        count.setLayoutParams(countParams);
        container.addView(count);

        TextView titleView = new TextView(ctx);
        titleView.setText(title);
        CodexTheme.setFace(titleView, CodexTheme.title(ctx));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        titleView.setTextColor(CodexTheme.TEXT_PRIMARY);
        titleView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        titleView.setLayoutParams(params);
        container.addView(titleView);
    }

    private static void addBody(Context ctx, LinearLayout container, String text) {
        TextView body = new TextView(ctx);
        body.setText(text);
        CodexTheme.setFace(body, CodexTheme.body(ctx));
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        body.setTextColor(CodexTheme.TEXT_SECONDARY);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        body.setLayoutParams(params);
        container.addView(body);
    }

    /** Page dots: the current screen ember, the others muted. */
    private static LinearLayout dotsRow(Context ctx, int current) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams rowParams = matchWrap();
        rowParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        rowParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        row.setLayoutParams(rowParams);
        for (int i = 0; i < SCREEN_COUNT; i++) {
            TextView dot = new TextView(ctx);
            dot.setText("●");
            CodexTheme.setFace(dot, CodexTheme.data(ctx));
            dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
            dot.setTextColor(i == current
                    ? CodexTheme.ACCENT_EMBER : CodexTheme.TEXT_MUTED);
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            dotParams.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            dotParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            dot.setLayoutParams(dotParams);
            row.addView(dot);
        }
        return row;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }
}

package com.castaway.sim;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Castaway Codex "World" and "More" sections (v1.8.9).
 *
 * <p>The v1.8.8 Control dock held these actions in its "..." overflow
 * (seed, reset, save, load, plus the older Refresh/Sync/Link/About).
 * Pedro asked for the dock to go away entirely ("We can get rid of
 * the time change bar"), and the sim runs in real time now, so the
 * actions moved here — the Codex tab, at the end of the book, where
 * they read as the world's own controls. The speed rows (2x/8x) are
 * gone with the speeds. Nothing else was dropped: Seed, Reset world,
 * Save now, Reload saved world, Link Drive folder, Sync pictures
 * now, Refresh, and About Castaway are all reachable from this
 * section, with the same sheets and confirmations the overflow had.
 *
 * <p>Presentation only from {@link CodexWidgets} + {@link CodexTheme}:
 * no raw hex, font name or spacing value appears here (sign-off
 * checklist 8.8). Plain Java + framework Views only, minSdk 26.
 */
public final class CodexWorld {

    private CodexWorld() {}

    /**
     * What the World section needs from the activity. Implemented by
     * MainActivity in buildRoot; every method is a real SimStore
     * operation, never a stub. This class never touches the sim.
     */
    public interface WorldControls {
        /** Current world seed, for the seed row. */
        String seedText();
        void saveNow();
        /** Reload the world from disk; false when nothing is saved. */
        boolean reloadWorld();
        /** Start a fresh world (random seed). Caller confirms first. */
        void resetWorld();
        /** Start a fresh world with the given seed. */
        void resetWorldWithSeed(long seed);
    }

    /**
     * Renders the World and More sections into {@code content} (the
     * Codex tab, after the system pages). Two infoboxes, the same
     * rows and strings the dock overflow had.
     */
    public static void addWorldSection(final CodexNav nav,
            final WorldControls controls, LinearLayout content) {
        final Context ctx = nav.context();

        content.addView(CodexWidgets.sectionHeader(ctx, "World"));
        List<CodexWidgets.InfoRow> worldRows = new ArrayList<>();
        worldRows.add(new CodexWidgets.InfoRow("Seed", controls.seedText(),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showSeedDialog(nav, controls);
                    }
                }));
        worldRows.add(new CodexWidgets.InfoRow("Reset world", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showResetDialog(nav, controls);
                    }
                }));
        worldRows.add(new CodexWidgets.InfoRow("Save now", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        controls.saveNow();
                        nav.showToast("Saved.");
                    }
                }));
        worldRows.add(new CodexWidgets.InfoRow("Reload saved world", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean ok = controls.reloadWorld();
                        nav.showToast(ok ? "Reloaded the saved world."
                                : "Nothing saved to reload.");
                    }
                }));
        content.addView(CodexWidgets.infobox(ctx, worldRows));

        content.addView(CodexWidgets.sectionHeader(ctx, "More"));
        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        rows.add(new CodexWidgets.InfoRow("Link Drive folder", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.linkDriveFolder();
                    }
                }));
        rows.add(new CodexWidgets.InfoRow("Sync pictures now", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.syncPicturesNow();
                    }
                }));
        rows.add(new CodexWidgets.InfoRow("Refresh", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.refresh();
                    }
                }));
        rows.add(new CodexWidgets.InfoRow("About Castaway", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        nav.showAbout();
                    }
                }));
        content.addView(CodexWidgets.infobox(ctx, rows));
    }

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

    private static TextView bodyLine(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        CodexTheme.setFace(tv, CodexTheme.body(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        tv.setTextColor(CodexTheme.TEXT_SECONDARY);
        tv.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        tv.setLayoutParams(lp);
        return tv;
    }

    /** Seed dialog: a number field prefilled with the current seed.
     *  Confirming starts a NEW world with that seed — the current
     *  world is gone, and the sheet says so before the button. */
    private static void showSeedDialog(final CodexNav nav,
            final WorldControls controls) {
        final Context ctx = nav.context();
        final Dialog dialog = new Dialog(ctx);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(pillDrawable(ctx,
                    CodexTheme.BG_SURFACE, 0, CodexTheme.RADIUS_CARD));
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout sheet = CodexWidgets.sheet(ctx);
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Seed"));
        sheet.addView(bodyLine(ctx,
                "Starts a new world with this seed. The current world is gone."));
        final EditText input = new EditText(ctx);
        CodexTheme.setFace(input, CodexTheme.data(ctx));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        input.setTextColor(CodexTheme.TEXT_PRIMARY);
        input.setText(controls.seedText());
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        input.setBackground(pillDrawable(ctx, CodexTheme.BG_CHIP,
                CodexTheme.LINE_HAIRLINE, CodexTheme.RADIUS_CARD));
        int pad = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        input.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        inputLp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        input.setLayoutParams(inputLp);
        sheet.addView(input);

        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        rows.add(new CodexWidgets.InfoRow("Use this seed", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String raw = input.getText().toString().trim();
                        long seed;
                        try {
                            seed = Long.parseLong(raw);
                        } catch (NumberFormatException e) {
                            dialog.dismiss();
                            nav.showToast("That seed is not a number.");
                            return;
                        }
                        dialog.dismiss();
                        controls.resetWorldWithSeed(seed);
                    }
                }));
        rows.add(new CodexWidgets.InfoRow("Cancel", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                    }
                }));
        sheet.addView(CodexWidgets.infobox(ctx, rows));

        scroll.addView(sheet);
        dialog.setContentView(scroll);
        dialog.show();
    }

    /** Reset confirmation: the world is destroyed, so the sheet says
     *  so and the button is a second, deliberate tap. */
    private static void showResetDialog(final CodexNav nav,
            final WorldControls controls) {
        final Context ctx = nav.context();
        final Dialog dialog = new Dialog(ctx);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(pillDrawable(ctx,
                    CodexTheme.BG_SURFACE, 0, CodexTheme.RADIUS_CARD));
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout sheet = CodexWidgets.sheet(ctx);
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Reset world"));
        sheet.addView(bodyLine(ctx,
                "Starts a new world from the beginning. The current world "
                        + "\u2014 every survivor, every log line \u2014 is gone."));
        List<CodexWidgets.InfoRow> rows = new ArrayList<>();
        rows.add(new CodexWidgets.InfoRow("Reset the world", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        controls.resetWorld();
                    }
                }));
        rows.add(new CodexWidgets.InfoRow("Cancel", "",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                    }
                }));
        sheet.addView(CodexWidgets.infobox(ctx, rows));

        scroll.addView(sheet);
        dialog.setContentView(scroll);
        dialog.show();
    }
}

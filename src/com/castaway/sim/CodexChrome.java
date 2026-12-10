package com.castaway.sim;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.castaway.sim.engine.Sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Castaway Codex navigation shell (CODEX-DESIGN.md section 4).
 *
 * <p>Bottom tab bar (5 tabs) plus the Settings sheet (doc 8.6).
 * Presentation only from {@link CodexWidgets} + {@link CodexTheme}:
 * no raw hex, font name or spacing value appears here (sign-off
 * checklist 8.8). Plain Java + framework Views only, minSdk 26.
 * Read-only Sim access; no RNG consumed, no sim state mutated.
 *
 * <p>ICONS: no icon font or icon assets exist in the app. {@code res/}
 * holds only the launcher drawables ({@code ic_launcher_background.xml},
 * {@code ic_launcher_foreground.xml}); the current UI draws its
 * hamburger as three Views and uses framework drawables
 * ({@code android.R.drawable.ic_menu_search} /
 * {@code ic_menu_mapmode}) for the magnifier and globe. No asset
 * pipeline was invented here. Each tab therefore uses a canvas-drawn
 * outline icon ({@link CodexWidgets.GlyphView}, doc 9.4: outline,
 * 20px, 1.5px stroke) above its label — map, users, notebook, book,
 * search — ember when active, muted when inactive, per the mockups.
 * (v1.8.6 used a geometric dash mark here instead; the mockups show
 * real icons, so the mark is gone.)
 *
 * <p>SETTINGS (v1.8.11, doc 5.12): the full Settings sheet — Cards
 * (pick 4 stats for survivor cards), Alerts (Critical / Warning
 * delivery, water-critical threshold with Restore default, Pause on
 * critical), Display (text size, reduce motion, show-the-tour-again,
 * Component gallery) — plus the pre-existing rows: Developer
 * inspector, picture-link status and actions, Refresh, About, version
 * line. Toggles and chip pickers come from {@link CodexWidgets}
 * ({@code toggleRow} / {@code chipPicker}, added by chunk B);
 * persistence is {@link CodexPrefs} ("castaway-ui"). Push delivery is
 * shown disabled: the app has no push infrastructure, only the quiet
 * foreground-service notification, so Push is never offered as live.
 * The notification-permission dialog (inventory row 27) has no
 * {@link CodexNav} action, so it has no row here; it stays a
 * first-launch activity dialog.
 */
public final class CodexChrome {

    private CodexChrome() {}

    /** App version shown on the Settings sheet. The only version
     *  literal in these files; it must match the manifest (1.8.11, vc28). */
    private static final String APP_VERSION = "1.8.11";

    /** Card-stats chip picker: at most 4 stats (doc 5.12). */
    private static final int CARD_PICK_MAX = 4;
    /** Single-choice chip pickers (alerts, text size): exactly 1. */
    private static final int SINGLE_PICK = 1;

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

    private static LinearLayout vertical(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    /**
     * Bottom tab bar (doc 4): 64dp tall plus the safe area, which the
     * host adds as bottom inset padding. Five tabs — Island
     * ({@link CodexNav#PAGE_HOME}), Survivors
     * ({@link CodexNav#PAGE_ROSTER}), Log ({@link CodexNav#PAGE_LOG}),
     * Codex ({@link CodexNav#PAGE_CODEX}), Search
     * ({@link CodexNav#PAGE_SEARCH}). Active tab: ember label + mark;
     * inactive: {@code text.muted}. Tapping Island calls
     * {@code nav.goHome()}; the other tabs call {@code nav.go(kind, 0)}
     * (the three new tab pages carry no entity id). Every tab meets
     * the 44dp minimum touch target (doc 10): the bar itself is 64dp
     * tall and each tab fills it. Active tab: ember outline icon +
     * ember label; inactive: muted icon + muted label (mockups).
     *
     * @param activeTab the page kind of the currently shown tab; for
     *                  entity pages (person, place, ...) no tab matches
     *                  and all five render inactive.
     */
    public static LinearLayout buildTabBar(final CodexNav nav, int activeTab) {
        final Context ctx = nav.context();
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(CodexTheme.BG_SURFACE);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.TAB_BAR_HEIGHT));
        bar.setLayoutParams(barParams);

        final String[] labels = {"Island", "Survivors", "Log", "Codex", "Search"};
        final int[] kinds = {CodexNav.PAGE_HOME, CodexNav.PAGE_ROSTER,
                CodexNav.PAGE_LOG, CodexNav.PAGE_CODEX, CodexNav.PAGE_SEARCH};
        final CodexWidgets.Glyph[] glyphs = {CodexWidgets.Glyph.MAP,
                CodexWidgets.Glyph.USERS, CodexWidgets.Glyph.NOTEBOOK,
                CodexWidgets.Glyph.BOOK, CodexWidgets.Glyph.SEARCH};
        for (int i = 0; i < labels.length; i++) {
            final int tabKind = kinds[i];
            final boolean active = (tabKind == activeTab);

            LinearLayout tab = vertical(ctx);
            tab.setGravity(Gravity.CENTER);
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            tab.setLayoutParams(tabParams);

            // Outline icon above the label (mockup): ember when active,
            // muted when inactive. No icon assets exist (see class doc).
            CodexWidgets.GlyphView icon = new CodexWidgets.GlyphView(ctx, glyphs[i],
                    active ? CodexTheme.ACCENT_EMBER : CodexTheme.TEXT_MUTED);
            int iconSize = CodexTheme.dp(ctx, CodexTheme.ICON_SIZE);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                    iconSize, iconSize);
            iconParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            icon.setLayoutParams(iconParams);
            tab.addView(icon);

            TextView label = new TextView(ctx);
            label.setText(labels[i]);
            CodexTheme.setFace(label, CodexTheme.label(ctx));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
            label.setTextColor(active ? CodexTheme.ACCENT_EMBER : CodexTheme.TEXT_MUTED);
            label.setGravity(Gravity.CENTER);
            tab.addView(label);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (tabKind == CodexNav.PAGE_HOME) {
                        nav.goHome();
                    } else {
                        nav.go(tabKind, 0);
                    }
                }
            });
            bar.addView(tab);
        }
        return bar;
    }

    /**
     * Settings sheet (doc 8.6 / 5.12): a Dialog styled as a Codex sheet
     * with grouped list rows, in this order:
     *
     * <ul>
     *   <li>While paused — a "Sim paused — Resume" row that clears the
     *       pause flag via {@link SimStore#setPaused} (which shifts the
     *       time anchor, so the paused span is never caught up).</li>
     *   <li>CARDS — "Pick 4 stats for survivor cards" chip picker over
     *       Health / Water / Food / Morale / Energy, max 4, persisted
     *       to {@code cardStats}.</li>
     *   <li>ALERTS — Critical row (Off / In-app; Push shown disabled
     *       with the sub-note "Push isn't available in this build"),
     *       Warning row (Off / In-app), "Water critical below"
     *       threshold with a Restore default action, "Pause on
     *       critical" toggle (default OFF).</li>
     *   <li>DISPLAY — Text size (Small / Default / Large),
     *       Reduce motion toggle, "Show me around again" (clears
     *       {@code intro_seen} so the tour replays on next launch),
     *       "Component gallery" (navigates to the gallery page).</li>
     *   <li>The pre-existing rows: Developer inspector, picture-link
     *       status + Link Drive folder, Sync pictures now, Refresh,
     *       About Castaway, version line "Castaway 1.8.11".</li>
     * </ul>
     *
     * <p>No manual pause control is added anywhere (Pedro removed pause
     * in v1.8.9); the only pause paths are the auto-pause toggle above
     * and this resume row.
     */
    public static void showSettings(final CodexNav nav, final Sim sim) {
        final Context ctx = nav.context();
        final Dialog dialog = new Dialog(ctx);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(pillDrawable(ctx,
                    CodexTheme.BG_SURFACE, 0, CodexTheme.RADIUS_CARD));
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout sheet = CodexWidgets.sheet(ctx);
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Settings"));

        // ---- paused: resume row on top (v1.8.11) ----
        if (CodexPrefs.isPaused(ctx)) {
            List<CodexWidgets.InfoRow> pausedRows = new ArrayList<>();
            pausedRows.add(new CodexWidgets.InfoRow("Sim paused", "Resume",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            SimStore.setPaused(false);
                            dialog.dismiss();
                            nav.refresh();
                        }
                    }));
            sheet.addView(CodexWidgets.infobox(ctx, pausedRows));
        }

        // ---- CARDS (doc 5.12) ----
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Cards"));
        TextView cardLabel = new TextView(ctx);
        cardLabel.setText("Pick 4 stats for survivor cards");
        CodexTheme.setFace(cardLabel, CodexTheme.body(ctx));
        cardLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        cardLabel.setTextColor(CodexTheme.TEXT_SECONDARY);
        LinearLayout.LayoutParams cardLabelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLabelParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        cardLabel.setLayoutParams(cardLabelParams);
        sheet.addView(cardLabel);
        final String[] cardOptions = {"Health", "Water", "Food", "Morale", "Energy"};
        boolean[] cardSelected = new boolean[cardOptions.length];
        Set<String> storedStats = CodexPrefs.getCardStats(ctx);
        for (int i = 0; i < cardOptions.length; i++) {
            cardSelected[i] = storedStats.contains(cardOptions[i]);
        }
        sheet.addView(CodexWidgets.chipPicker(ctx, cardOptions, cardSelected,
                CARD_PICK_MAX,
                new CodexWidgets.ChipPickListener() {
                    @Override public void onPick(int index, boolean selected) {
                        Set<String> stats = CodexPrefs.getCardStats(ctx);
                        if (selected) {
                            stats.add(cardOptions[index]);
                        } else {
                            stats.remove(cardOptions[index]);
                        }
                        CodexPrefs.setCardStats(ctx, stats);
                    }
                }));

        // ---- ALERTS (doc 5.12) ----
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Alerts"));
        final String[] alertOptions = {"Off", "In-app"};
        final String[] alertValues = {CodexPrefs.ALERT_OFF, CodexPrefs.ALERT_IN_APP};
        // Critical delivery.
        sheet.addView(CodexWidgets.chipPicker(ctx, alertOptions,
                singleSelected(alertIndex(CodexPrefs.getAlertCritical(ctx)), alertOptions.length),
                SINGLE_PICK,
                new CodexWidgets.ChipPickListener() {
                    @Override public void onPick(int index, boolean selected) {
                        if (selected) {
                            CodexPrefs.setAlertCritical(ctx, alertValues[index]);
                        }
                    }
                }));
        // Push is shown but disabled: no push infrastructure exists,
        // only the quiet foreground-service notification.
        List<CodexWidgets.InfoRow> pushRows = new ArrayList<>();
        pushRows.add(new CodexWidgets.InfoRow("Push",
                "Push isn't available in this build"));
        sheet.addView(CodexWidgets.infobox(ctx, pushRows));
        // Warning delivery.
        sheet.addView(CodexWidgets.chipPicker(ctx, alertOptions,
                singleSelected(alertIndex(CodexPrefs.getAlertWarning(ctx)), alertOptions.length),
                SINGLE_PICK,
                new CodexWidgets.ChipPickListener() {
                    @Override public void onPick(int index, boolean selected) {
                        if (selected) {
                            CodexPrefs.setAlertWarning(ctx, alertValues[index]);
                        }
                    }
                }));
        // Water-critical threshold, with Restore default.
        List<CodexWidgets.InfoRow> waterRows = new ArrayList<>();
        waterRows.add(new CodexWidgets.InfoRow("Water critical below",
                String.valueOf(CodexPrefs.getWaterCriticalBelow(ctx))));
        sheet.addView(CodexWidgets.infobox(ctx, waterRows));
        TextView restoreDefault = CodexWidgets.secondaryButton(ctx, "Restore default",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        CodexPrefs.setWaterCriticalBelow(ctx,
                                CodexTheme.STATUS_CRITICAL_AT);
                        dialog.dismiss();
                        showSettings(nav, sim);
                    }
                });
        sheet.addView(restoreDefault);
        // Auto-pause on Critical.
        sheet.addView(CodexWidgets.toggleRow(ctx, "Pause on critical",
                "Pauses the island when someone turns critical",
                CodexPrefs.isPauseOnCritical(ctx),
                new CodexWidgets.ToggleListener() {
                    @Override public void onToggle(boolean on) {
                        CodexPrefs.setPauseOnCritical(ctx, on);
                    }
                }));

        // ---- DISPLAY (doc 5.12) ----
        sheet.addView(CodexWidgets.sectionHeader(ctx, "Display"));
        final String[] sizeOptions = {"Small", "Default", "Large"};
        final float[] sizeValues = {CodexPrefs.TEXT_SCALE_SMALL,
                CodexPrefs.TEXT_SCALE_DEFAULT, CodexPrefs.TEXT_SCALE_LARGE};
        sheet.addView(CodexWidgets.chipPicker(ctx, sizeOptions,
                singleSelected(sizeIndex(CodexPrefs.getTextScale(ctx)), sizeOptions.length),
                SINGLE_PICK,
                new CodexWidgets.ChipPickListener() {
                    @Override public void onPick(int index, boolean selected) {
                        if (selected) {
                            CodexPrefs.setTextScale(ctx, sizeValues[index]);
                        }
                    }
                }));
        sheet.addView(CodexWidgets.toggleRow(ctx, "Reduce motion", "",
                CodexPrefs.isReduceMotion(ctx),
                new CodexWidgets.ToggleListener() {
                    @Override public void onToggle(boolean on) {
                        CodexPrefs.setReduceMotion(ctx, on);
                    }
                }));
        List<CodexWidgets.InfoRow> tourRows = new ArrayList<>();
        tourRows.add(new CodexWidgets.InfoRow("Show me around again",
                "Show the first-run tour again",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        CodexPrefs.clearIntroSeen(ctx);
                        dialog.dismiss();
                    }
                }));
        sheet.addView(CodexWidgets.infobox(ctx, tourRows));
        List<CodexWidgets.InfoRow> galleryRows = new ArrayList<>();
        galleryRows.add(new CodexWidgets.InfoRow("Component gallery", "Open",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        // CodexNav has no PAGE_GALLERY constant yet
                        // (chunk contract: PAGE_GALLERY = 107); use the
                        // literal until the constant lands.
                        nav.go(107, 0);
                    }
                }));
        sheet.addView(CodexWidgets.infobox(ctx, galleryRows));

        // ---- pre-existing rows (unchanged) ----
        List<CodexWidgets.InfoRow> devRows = new ArrayList<>();
        devRows.add(new CodexWidgets.InfoRow("Developer inspector", "Open",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        CodexInspector.show(nav, sim);
                    }
                }));
        sheet.addView(CodexWidgets.infobox(ctx, devRows));

        List<CodexWidgets.InfoRow> pictureRows = new ArrayList<>();
        pictureRows.add(new CodexWidgets.InfoRow("Picture link status",
                nav.driveLinkStatus()));
        sheet.addView(CodexWidgets.infobox(ctx, pictureRows));

        TextView linkFolder = CodexWidgets.secondaryButton(ctx, "Link Drive folder",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        nav.linkDriveFolder();
                    }
                });
        sheet.addView(linkFolder);

        TextView syncNow = CodexWidgets.secondaryButton(ctx, "Sync pictures now",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        nav.syncPicturesNow();
                    }
                });
        sheet.addView(syncNow);

        TextView refresh = CodexWidgets.secondaryButton(ctx, "Refresh",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        nav.refresh();
                    }
                });
        sheet.addView(refresh);

        TextView about = CodexWidgets.secondaryButton(ctx, "About Castaway",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        nav.showAbout();
                    }
                });
        sheet.addView(about);

        TextView version = new TextView(ctx);
        version.setText("Castaway " + APP_VERSION);
        CodexTheme.setFace(version, CodexTheme.body(ctx));
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        version.setTextColor(CodexTheme.TEXT_MUTED);
        version.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams versionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        versionParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        version.setLayoutParams(versionParams);
        sheet.addView(version);

        scroll.addView(sheet);
        dialog.setContentView(scroll);
        dialog.show();
    }

    /** Single-selection array for a chipPicker: just {@code index}. */
    private static boolean[] singleSelected(int index, int length) {
        boolean[] selected = new boolean[length];
        if (index >= 0 && index < selected.length) {
            selected[index] = true;
        }
        return selected;
    }

    /** Index of an alert value ("off" -> 0, anything else -> 1). */
    private static int alertIndex(String value) {
        return CodexPrefs.ALERT_OFF.equals(value) ? 0 : 1;
    }

    /** Index of a text scale (nearest of 0.9 / 1.0 / 1.15). */
    private static int sizeIndex(float scale) {
        if (scale < 0.95f) {
            return 0;
        }
        if (scale < 1.075f) {
            return 1;
        }
        return 2;
    }
}

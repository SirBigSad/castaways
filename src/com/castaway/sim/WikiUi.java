package com.castaway.sim;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.castaway.sim.engine.Sim;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Shared view-building helpers for the Castaway living wiki.
 *
 * <p>All views are built in code (framework Views only, no XML layouts).
 * Colors come from the theme resources (values/ + values-night/) — nothing
 * here hardcodes a light-only palette except the semantic health colors
 * (green/amber/red), which read on both themes.
 */
public final class WikiUi {

    private WikiUi() {}

    // ------------------------------------------------------------------ sizes

    public static int dp(Context ctx, int dp) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return (int) (dp * d + 0.5f);
    }

    public static int sp(Context ctx, int sp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                ctx.getResources().getDisplayMetrics());
    }

    // ----------------------------------------------------------------- colors

    public static int color(Context ctx, int resId) {
        return ctx.getResources().getColor(resId, ctx.getTheme());
    }

    public static int textPrimary(Context ctx) { return color(ctx, R.color.text_primary); }
    public static int textSecondary(Context ctx) { return color(ctx, R.color.text_secondary); }
    public static int sea(Context ctx) { return color(ctx, R.color.sea); }
    /** Codex link colour — ember, the only brand accent (CODEX-DESIGN.md §3);
     *  used for all tappable links and infobox values (mockups: names and
     *  values render in ember, never platform blue). */
    public static int linkColor(Context ctx) { return CodexTheme.ACCENT_EMBER; }
    public static int coral(Context ctx) { return color(ctx, R.color.coral); }
    public static int palm(Context ctx) { return color(ctx, R.color.palm); }
    public static int cardBg(Context ctx) { return color(ctx, R.color.card_bg); }
    public static int barTrack(Context ctx) { return color(ctx, R.color.bar_track); }
    public static int dividerColor(Context ctx) { return color(ctx, R.color.divider_color); }

    /** Semantic health color: green -> amber -> orange -> red. Same both themes. */
    public static int healthColor(double value) {
        if (value >= 90) return 0xFF2E8B57;
        if (value >= 70) return 0xFFB7791F;
        if (value >= 50) return 0xFFDD6B20;
        return 0xFFC92A2A;
    }

    /** Bar color for a 0..100 "good when high" value (needs, will to live). */
    public static int goodHighColor(double value) {
        if (value >= 60) return 0xFF2E8B57;
        if (value >= 35) return 0xFFB7791F;
        return 0xFFC92A2A;
    }

    /** Bar color for a 0..100 "bad when high" value (stress, fear, grief). */
    public static int badHighColor(double value) {
        if (value >= 60) return 0xFFC92A2A;
        if (value >= 35) return 0xFFB7791F;
        return 0xFF2E8B57;
    }

    /** Avatar background palette (fixed hues, readable on both themes). */
    public static final int[] AVATAR_COLORS = {
        0xFF0F5E6E, 0xFFC05621, 0xFF2E8B57, 0xFF8E6FB8, 0xFF2B6CB0,
        0xFF975A16, 0xFF285E61, 0xFF9B2C2C, 0xFF4A5568, 0xFF0E7490
    };

    // -------------------------------------------------------------- containers

    /** A flat section block: no background drawable, spacing preserved. */
    public static LinearLayout card(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = dp(ctx, 10);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 8);
        card.setLayoutParams(lp);
        return card;
    }

    /**
     * A Wikipedia-style infobox: square-cornered bordered box with a
     * centered bold title, an optional full-width image with an italic
     * centered caption, then one kvRow per rows entry (label, value).
     * Entries with a null or empty value are skipped.
     *
     * <p>v1.6.2: the full-width form is kept for callers that need it, but
     * article pages use {@link #infoboxNarrow} inside
     * {@link #floatedHeader} — the mockup floats the box narrow on the
     * right, beside the title, instead of stacking it below.
     */
    public static LinearLayout infobox(Context ctx, String title, Bitmap image, String caption,
                                       java.util.List<String[]> rows) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardBg(ctx));
        bg.setCornerRadius(0);
        bg.setStroke(dp(ctx, 1), dividerColor(ctx));
        box.setBackground(bg);
        int p = dp(ctx, 12);
        box.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 12);
        box.setLayoutParams(lp);

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        setFace(t, sansBold(ctx));
        noMidWordBreak(t);
        t.setTextColor(textPrimary(ctx));
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(t);

        if (image != null) {
            ImageView iv = picture(ctx, image, 180);
            if (iv != null) box.addView(iv);
            if (caption != null) {
                TextView cap = new TextView(ctx);
                cap.setText(caption);
                cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                setFace(cap, sansItalic(ctx));
                noMidWordBreak(cap);
                cap.setTextColor(textSecondary(ctx));
                cap.setGravity(Gravity.CENTER);
                cap.setLineSpacing(0, 1.25f);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                clp.bottomMargin = dp(ctx, 12);
                cap.setLayoutParams(clp);
                box.addView(cap);
            }
        }

        if (rows != null) {
            for (String[] row : rows) {
                if (row == null || row.length < 2) continue;
                String value = row[1];
                if (value == null || value.isEmpty()) continue;
                box.addView(kvRow(ctx, row[0], value));
            }
        }
        return box;
    }

    /**
     * v1.6.2: the mockup's floated infobox — the same bordered box as
     * {@link #infobox}, but sized for a ~42%-wide right-hand column:
     * smaller type, a shorter picture, and narrow kv rows whose labels
     * are white and whose values are ember. No LayoutParams are set
     * here; {@link #floatedHeader} sizes it. The GradientDrawable
     * background is what the harness uses to find the infobox.
     */
    public static LinearLayout infoboxNarrow(Context ctx, String title, Bitmap image,
                                             String caption, java.util.List<String[]> rows) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardBg(ctx));
        bg.setCornerRadius(0);
        bg.setStroke(dp(ctx, 1), dividerColor(ctx));
        box.setBackground(bg);
        int p = dp(ctx, 10);
        box.setPadding(p, p, p, p);

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setFace(t, sansBold(ctx));
        noMidWordBreak(t);
        t.setTextColor(textPrimary(ctx));
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(t);

        if (image != null) {
            // Fixed-height CENTER_CROP band (no adjustViewBounds): a wide
            // panorama (the beach bitmap is 3:1) must fill the band like
            // the mockup's landscape infobox picture, not shrink to a thin
            // aspect strip with a gap below it.
            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(image);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setAdjustViewBounds(false);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 120));
            ilp.bottomMargin = dp(ctx, 12);
            iv.setLayoutParams(ilp);
            box.addView(iv);
            if (caption != null && !caption.isEmpty()) {
                TextView cap = new TextView(ctx);
                cap.setText(caption);
                cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                setFace(cap, sansItalic(ctx));
                noMidWordBreak(cap);
                cap.setTextColor(textPrimary(ctx));
                cap.setGravity(Gravity.CENTER);
                cap.setLineSpacing(0, 1.25f);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                clp.bottomMargin = dp(ctx, 8);
                cap.setLayoutParams(clp);
                box.addView(cap);
            }
        }

        if (rows != null) {
            for (String[] row : rows) {
                if (row == null || row.length < 2) continue;
                String value = row[1];
                if (value == null || value.isEmpty()) continue;
                box.addView(kvRowNarrow(ctx, row[0], value));
            }
        }
        return box;
    }

    /**
     * v1.6.2: a floated article header row — the left column (title, date
     * line, tabs) takes ~58% and the infobox ~42% on the right, top
     * aligned, as in the mockup. The infobox gets width 0 + weight 0.72
     * against the left column's weight 1.
     */
    public static LinearLayout floatedHeader(Context ctx, LinearLayout left,
                                             LinearLayout infobox) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(ctx, 8);
        row.setLayoutParams(rlp);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        llp.rightMargin = dp(ctx, 12);
        left.setLayoutParams(llp);
        row.addView(left);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.72f);
        infobox.setLayoutParams(ilp);
        row.addView(infobox);
        return row;
    }

    public static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(dividerColor(ctx));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        lp.topMargin = dp(ctx, 6);
        lp.bottomMargin = dp(ctx, 6);
        v.setLayoutParams(lp);
        return v;
    }

    /**
     * A full-width illustration (portrait, place, thing or event art), cropped
     * to fill. Returns null when the bitmap is null so call sites can fall
     * back. The illustrations are theme-neutral: never tinted.
     */
    public static ImageView picture(Context ctx, Bitmap bmp, int heightDp) {
        if (bmp == null) return null;
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setAdjustViewBounds(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, heightDp));
        lp.bottomMargin = dp(ctx, 12);
        iv.setLayoutParams(lp);
        return iv;
    }

    // ------------------------------------------------------------- bundled fonts
    // v1.6.2 Phase 1b (device-truth): Pedro's Galaxy renders every
    // system face — Typeface.SERIF, DEFAULT, DEFAULT_BOLD — as a BOLD
    // SANS (his phone screenshots of v1.6.1 prove it: the 38sp serif
    // title is bold sans, section headings are bold sans, body text
    // that sets no typeface at all is bold). Nothing in code or in
    // res/ asks for bold there, so the substitution is device-level
    // (Samsung font style / bold-font override) and no system face
    // can be trusted on his phone. The fix is real font files bundled
    // in the APK (assets/fonts/, Noto Serif + Noto Sans, SIL OFL 1.1 —
    // see OFL.txt beside them), loaded once and applied explicitly
    // everywhere text is built. Every helper below sets its face at
    // its intrinsic weight and clears fake bold on the paint, so the
    // device override has nothing to substitute and nothing to embolden.
    // A load failure falls back to the matching system face so the app
    // never crashes over a font; the harness asserts the bundled
    // instance is what actually lands on the views.
    private static Typeface serifFace, sansFace, sansBoldFace, sansItalicFace;

    private static Typeface loadFont(Context ctx, String asset, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), asset);
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Regular-weight serif — article titles and section headings. */
    public static Typeface serif(Context ctx) {
        if (serifFace == null) {
            serifFace = loadFont(ctx, "fonts/NotoSerif-Regular.ttf", Typeface.SERIF);
        }
        return serifFace;
    }

    /** Regular-weight sans — body, small text, date line, values. */
    public static Typeface sans(Context ctx) {
        if (sansFace == null) {
            sansFace = loadFont(ctx, "fonts/NotoSans-Regular.ttf", Typeface.DEFAULT);
        }
        return sansFace;
    }

    /** Bold sans — links, infobox titles, kv labels, intended bold. */
    public static Typeface sansBold(Context ctx) {
        if (sansBoldFace == null) {
            sansBoldFace = loadFont(ctx, "fonts/NotoSans-Bold.ttf", Typeface.DEFAULT_BOLD);
        }
        return sansBoldFace;
    }

    /** Italic sans — captions, thoughts, dreams, quoted inner voice. */
    public static Typeface sansItalic(Context ctx) {
        if (sansItalicFace == null) {
            sansItalicFace = loadFont(ctx, "fonts/NotoSans-Italic.ttf",
                    Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
        }
        return sansItalicFace;
    }

    /** Apply a bundled face at its intrinsic weight. The one-arg
     *  setTypeface keeps the exact cached instance (so the harness can
     *  assert identity), and fake bold is cleared explicitly: the face
     *  already carries its own weight, and a device-level bold override
     *  must not get a second bite via the paint flag. */
    public static void setFace(TextView tv, Typeface face) {
        tv.setTypeface(face);
        tv.getPaint().setFakeBoldText(false);
    }

    /** Flowing text wraps at word boundaries only — never mid-word,
     *  never hyphenated. The device screenshots showed "Stream" split
     *  across three lines (Str/ea/m) under the default high-quality
     *  break strategy; SIMPLE moves a too-long word to the next line
     *  whole instead. Applied to every flowing text helper. */
    public static void noMidWordBreak(TextView tv) {
        tv.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
    }

    // -------------------------------------------------------------------- text

    public static TextView title(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 38);
        setFace(tv, serif(ctx));
        tv.setTextColor(textPrimary(ctx));
        noMidWordBreak(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    public static TextView sectionTitle(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        setFace(tv, serif(ctx));
        tv.setTextColor(textPrimary(ctx));
        noMidWordBreak(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 12);
        lp.bottomMargin = dp(ctx, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    /** v1.6.2: the prominent white date/time line under the article title
     *  ("Day 56 · 10:07 PM (night) · Thu, Jan 21, 2027 · 10:07 PM"). */
    public static TextView dateLine(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        setFace(tv, sans(ctx));
        tv.setTextColor(textPrimary(ctx));
        tv.setLineSpacing(0, 1.25f);
        noMidWordBreak(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    /**
     * A Wikipedia section heading: the serif section title followed by a
     * full-width divider rule (2dp above, 8dp below).
     */
    public static LinearLayout sectionHeader(Context ctx, String text) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        header.addView(sectionTitle(ctx, text));
        View rule = divider(ctx);
        LinearLayout.LayoutParams rlp = (LinearLayout.LayoutParams) rule.getLayoutParams();
        rlp.topMargin = dp(ctx, 2);
        rlp.bottomMargin = dp(ctx, 6);
        rule.setLayoutParams(rlp);
        header.addView(rule);
        return header;
    }

    public static TextView body(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setFace(tv, sans(ctx));
        tv.setTextColor(textPrimary(ctx));
        tv.setLineSpacing(0, 1.25f);
        noMidWordBreak(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    public static TextView small(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        setFace(tv, sans(ctx));
        tv.setTextColor(textSecondary(ctx));
        tv.setLineSpacing(0, 1.25f);
        noMidWordBreak(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    /** A tappable link (ember, underlined, bold — the mockup's links are bold). */
    public static TextView link(Context ctx, String text, final View.OnClickListener onClick) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setFace(tv, sansBold(ctx));
        tv.setTextColor(linkColor(ctx));
        tv.setPaintFlags(tv.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        tv.setOnClickListener(onClick);
        noMidWordBreak(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    /** A row: bold label on the left, value on the right (wraps). */
    public static LinearLayout kvRow(Context ctx, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView k = new TextView(ctx);
        k.setText(label);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setFace(k, sansBold(ctx));
        k.setTextColor(textPrimary(ctx));
        noMidWordBreak(k);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                dp(ctx, 132), LinearLayout.LayoutParams.WRAP_CONTENT);
        k.setLayoutParams(klp);
        TextView v = new TextView(ctx);
        v.setText(value == null ? "" : value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setFace(v, sans(ctx));
        v.setTextColor(textPrimary(ctx));
        noMidWordBreak(v);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        v.setLayoutParams(vlp);
        row.addView(k);
        row.addView(v);
        return row;
    }

    /**
     * v1.6.2: a kv row for the narrow floated infobox — small type, label
     * and value split 50/50, label white bold, value ember (the
     * mockup renders every infobox value in ember).
     *
     * <p>v1.6.2 Phase 1b: the label is WRAP_CONTENT, not a 50% weight.
     * At 12sp bold the longest labels ("Population", "Coordinates")
     * are wider than half the ~42% box, so the weighted form split
     * "Population" mid-word (Populatio/n) in the harness render. The
     * label now takes what it needs and the value flexes around it.
     */
    public static LinearLayout kvRowNarrow(Context ctx, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView k = new TextView(ctx);
        k.setText(label);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        setFace(k, sansBold(ctx));
        k.setTextColor(textPrimary(ctx));
        noMidWordBreak(k);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        klp.rightMargin = dp(ctx, 4);
        k.setLayoutParams(klp);
        TextView v = new TextView(ctx);
        v.setText(value == null ? "" : value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        setFace(v, sans(ctx));
        v.setTextColor(linkColor(ctx));
        noMidWordBreak(v);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        v.setLayoutParams(vlp);
        row.addView(k);
        row.addView(v);
        return row;
    }

    /** A 0..100 bar with a label and a numeric value. */
    public static LinearLayout barRow(Context ctx, String label, double value, int barColor) {
        return barRow(ctx, label, value, barColor, "");
    }

    /** Same, with a suffix on the value (e.g. "%"). */
    public static LinearLayout barRow(Context ctx, String label, double value, int barColor,
                                      String suffix) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 3);
        lp.bottomMargin = dp(ctx, 3);
        row.setLayoutParams(lp);

        TextView k = new TextView(ctx);
        k.setText(label);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        setFace(k, sans(ctx));
        k.setTextColor(textPrimary(ctx));
        noMidWordBreak(k);
        k.setLayoutParams(new LinearLayout.LayoutParams(
                dp(ctx, 108), LinearLayout.LayoutParams.WRAP_CONTENT));

        ProgressBar bar = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress((int) Math.round(Math.max(0, Math.min(100, value))));
        bar.setProgressTintList(ColorStateList.valueOf(barColor));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(barTrack(ctx)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                0, dp(ctx, 12), 1f);
        bar.setLayoutParams(blp);

        TextView v = new TextView(ctx);
        v.setText(String.valueOf((int) Math.round(value)) + suffix);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        setFace(v, sans(ctx));
        v.setTextColor(textSecondary(ctx));
        noMidWordBreak(v);
        v.setGravity(Gravity.END);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                dp(ctx, 44), LinearLayout.LayoutParams.WRAP_CONTENT));

        row.addView(k);
        row.addView(bar);
        row.addView(v);
        return row;
    }

    /**
     * Text with one tappable name span: the person's name is a link, the rest
     * is plain body text. Used for log lines.
     */
    public static TextView linkedNameLine(Context ctx, String name, String rest,
                                          final View.OnClickListener onClick) {
        TextView tv = new TextView(ctx);
        // v1.8.2: the entry itself often starts with the person's name
        // ("Sophie picks up a shell...") — prepending it again read
        // "Sophie — Sophie picks up...". When the text already starts
        // with the name, link the name in place instead of doubling it.
        String full = (rest.startsWith(name + " ") || rest.startsWith(name + "'s") || rest.equals(name))
                ? rest : name + " — " + rest;
        SpannableString ss = new SpannableString(full);
        ClickableSpan span = new ClickableSpan() {
            @Override public void onClick(View widget) { onClick.onClick(widget); }
            @Override public void updateDrawState(TextPaint ds) {
                ds.setColor(linkColor(ctx));
                ds.setUnderlineText(true);
                ds.setFakeBoldText(true);
            }
        };
        ss.setSpan(span, 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        setFace(tv, sans(ctx));
        tv.setTextColor(textPrimary(ctx));
        tv.setLineSpacing(0, 1.2f);
        noMidWordBreak(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    /**
     * An inner thought, rendered distinctly from events: italic, with the
     * thinker's name as a link — "Maya thinks: I keep reaching for my
     * phone." Thoughts are private; only the log and the person's page
     * show them, and the name link is the only interaction.
     */
    public static TextView thoughtLine(Context ctx, String name, String text,
                                       final View.OnClickListener onClick) {
        TextView tv = new TextView(ctx);
        String full = name + " thinks: \u201c" + text + "\u201d";
        SpannableString ss = new SpannableString(full);
        ClickableSpan span = new ClickableSpan() {
            @Override public void onClick(View widget) { onClick.onClick(widget); }
            @Override public void updateDrawState(TextPaint ds) {
                ds.setColor(linkColor(ctx));
                ds.setUnderlineText(true);
                ds.setFakeBoldText(true);
            }
        };
        ss.setSpan(span, 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new StyleSpan(Typeface.ITALIC), 0, full.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        setFace(tv, sansItalic(ctx));
        tv.setTextColor(textPrimary(ctx));
        tv.setLineSpacing(0, 1.2f);
        noMidWordBreak(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    // v1.4 dreams/reflections: a dream line and a plain italic line
    // (for moral deliberations), both rendered like thoughts — italic,
    // with the person's name as a link.
    /**
     * A dream, rendered distinctly from events: italic, with the
     * dreamer's name as a link — "Maya dreams: I dreamt a boat came…".
     * Dreams are private; only the log and the person's page show them.
     */
    public static TextView dreamLine(Context ctx, String name, String text,
                                     final View.OnClickListener onClick) {
        TextView tv = new TextView(ctx);
        String full = name + " dreams: \u201c" + text + "\u201d";
        SpannableString ss = new SpannableString(full);
        ClickableSpan span = new ClickableSpan() {
            @Override public void onClick(View widget) { onClick.onClick(widget); }
            @Override public void updateDrawState(TextPaint ds) {
                ds.setColor(linkColor(ctx));
                ds.setUnderlineText(true);
                ds.setFakeBoldText(true);
            }
        };
        ss.setSpan(span, 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new StyleSpan(Typeface.ITALIC), 0, full.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        setFace(tv, sansItalic(ctx));
        tv.setTextColor(textPrimary(ctx));
        tv.setLineSpacing(0, 1.2f);
        noMidWordBreak(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    /**
     * A log line rendered italic with the person's name as a link —
     * "Maya — There's barely anything left to eat…". Used for moral
     * deliberations, which are inner voice (italic) but not thoughts.
     */
    public static TextView italicLine(Context ctx, String name, String text,
                                      final View.OnClickListener onClick) {
        TextView tv = new TextView(ctx);
        // v1.8.2: same doubled-name guard as linkedNameLine — when the
        // text already starts with the person's name, link it in place.
        String full = (text.startsWith(name + " ") || text.startsWith(name + "'s") || text.equals(name))
                ? text : name + " — " + text;
        SpannableString ss = new SpannableString(full);
        ClickableSpan span = new ClickableSpan() {
            @Override public void onClick(View widget) { onClick.onClick(widget); }
            @Override public void updateDrawState(TextPaint ds) {
                ds.setColor(linkColor(ctx));
                ds.setUnderlineText(true);
                ds.setFakeBoldText(true);
            }
        };
        ss.setSpan(span, 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new StyleSpan(Typeface.ITALIC), 0, full.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        setFace(tv, sansItalic(ctx));
        tv.setTextColor(textPrimary(ctx));
        tv.setLineSpacing(0, 1.2f);
        noMidWordBreak(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    /** Tapped when the user picks a category at the bottom of a page. */
    public interface OnCategoryClick {
        void onCategory(String category);
    }

    /**
     * Wikipedia-style category footer: a divider rule, then
     * "Categories: " followed by each category as a blue underlined
     * link, separated by " · ". Tapping a category calls cb.
     */
    public static View categories(Context ctx, String[] cats, final OnCategoryClick cb) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 12);
        box.setLayoutParams(lp);
        box.addView(divider(ctx));

        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        setFace(tv, sans(ctx));
        tv.setTextColor(textSecondary(ctx));
        tv.setLineSpacing(0, 1.25f);
        noMidWordBreak(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (cats != null && cats.length > 0) {
            StringBuilder sb = new StringBuilder("Categories: ");
            for (int i = 0; i < cats.length; i++) {
                if (i > 0) sb.append(" · ");
                sb.append(cats[i]);
            }
            SpannableString ss = new SpannableString(sb.toString());
            int pos = "Categories: ".length();
            for (int i = 0; i < cats.length; i++) {
                final String cat = cats[i];
                final int start = pos;
                final int end = pos + cat.length();
                ClickableSpan span = new ClickableSpan() {
                    @Override public void onClick(View widget) { cb.onCategory(cat); }
                    @Override public void updateDrawState(TextPaint ds) {
                        ds.setColor(linkColor(ctx));
                        ds.setUnderlineText(true);
                    }
                };
                ss.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                pos = end + 3; // past the " · " separator
            }
            tv.setText(ss);
        } else {
            tv.setText("Categories: ");
        }
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
        box.addView(tv);
        return box;
    }

    // --------------------------------------------------------------- formatting

    /** "fishing" -> "Fishing"; "FIRE_MAKING" -> "Fire making". */
    public static String pretty(String enumName) {
        if (enumName == null) return "";
        String s = enumName.toLowerCase(Locale.US).replace('_', ' ');
        if (s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Real-world date/time for an epoch millis, in the device timezone. */
    public static String fmtDateTime(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.getDefault());
        return f.format(new Date(epochMs));
    }

    /** Real-world date only, e.g. "Tue, Dec 29, 2026". For the island
     *  date lines, which already carry the island clock ("Day 31 ·
     *  1:26 AM (night)"); appending fmtDateTime there would print the
     *  time twice — island time IS the device time, so the two times
     *  are always identical. (v1.8.11 fix.) */
    public static String fmtDate(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault());
        return f.format(new Date(epochMs));
    }

    /** Island clock: "Day 4 · 2:30 PM (night)". The hour and minute come
     *  from the island minute-of-day, so the device-clock alignment
     *  (v1.6) shows here too — the island time IS the device local time. */
    public static String fmtIslandTime(Sim sim) {
        int minuteOfDay = sim.minuteOfDay();
        int hour = minuteOfDay / 60;
        int min = minuteOfDay % 60;
        String ampm = hour >= 12 ? "PM" : "AM";
        int h12 = hour % 12;
        if (h12 == 0) h12 = 12;
        return "Day " + (sim.dayNumber() + 1) + " · " + h12 + ":"
                + String.format(Locale.US, "%02d", min) + " " + ampm
                + (sim.isNight() ? " (night)" : " (day)");
    }

    /** Sim minute -> "Day 4, 2:30 PM". Uses the sim's clock offset, so
     *  historical minutes display in the same island time as the live clock. */
    public static String fmtSimMinute(Sim sim, long minute) {
        long day = minute / Sim.DAY_MINUTES;
        int hour = sim.hourOfMinute(minute);
        int min = sim.minuteOfMinute(minute);
        String ampm = hour >= 12 ? "PM" : "AM";
        int h12 = hour % 12;
        if (h12 == 0) h12 = 12;
        return "Day " + (day + 1) + ", " + h12 + ":"
                + String.format(Locale.US, "%02d", min) + " " + ampm;
    }

    /** One clock time, 12-hour with AM/PM: "2:18 PM" (no leading zero on
     *  the hour, two-digit minutes; midnight 12:00 AM, noon 12:00 PM).
     *  THE single clock formatter for the app (v1.8.9) — every displayed
     *  clock time routes through here; the sim's internal minutes stay
     *  untouched. */
    public static String clock12(int hour24, int minute) {
        String ampm = hour24 >= 12 ? "PM" : "AM";
        int h12 = hour24 % 12;
        if (h12 == 0) h12 = 12;
        return h12 + ":" + String.format(Locale.US, "%02d", minute) + " " + ampm;
    }

    public static String affinityWord(double v) {
        if (v >= 50) return "close";
        if (v >= 25) return "warm";
        if (v >= 5) return "friendly";
        if (v > -5) return "neutral";
        if (v >= -25) return "cool";
        if (v >= -50) return "tense";
        return "hostile";
    }

    public static String signed(double v) {
        return (v >= 0 ? "+" : "") + (int) Math.round(v);
    }

    /** Whole days between two sim minutes, for "expires in N days" text. */
    public static String daysLeft(long nowMinute, long expiryMinute) {
        if (expiryMinute == Long.MAX_VALUE) return "does not spoil";
        long left = expiryMinute - nowMinute;
        if (left <= 0) return "spoiled";
        long days = left / Sim.DAY_MINUTES;
        long hours = (left % Sim.DAY_MINUTES) / 60;
        if (days > 0) return days + "d " + hours + "h left";
        return hours + "h left";
    }
}

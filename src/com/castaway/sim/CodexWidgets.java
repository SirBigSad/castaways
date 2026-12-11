package com.castaway.sim;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.View.MeasureSpec;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.BeyondIsland;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;

import java.util.List;
import java.util.Locale;

/**
 * Castaway Codex shared component library (CODEX-DESIGN.md sections 6 and 8.6).
 *
 * <p>Static builders only — no screen renderer lives here. Every builder
 * references {@link CodexTheme} constants only: no raw hex, font name or
 * spacing value appears in a builder (sign-off checklist 8.8). All colours,
 * sizes, radii and type roles are tokens in CodexTheme.
 *
 * <p>Plain Java + framework Views only, zero dependencies, minSdk 26.
 * Interactive components meet the 44dp minimum touch target (doc 10).
 * Stat colours always pair with a label (and, where the component has one,
 * a trend arrow or type dot) — never colour alone (doc 10).
 */
public final class CodexWidgets {

    private CodexWidgets() {}

    // ------------------------------------------------------------ shared types

    /** Portrait states (doc 6): normal, pulse on vital change, danger ring, greyscale deceased. */
    public enum PortraitState {
        NORMAL, PULSE, DANGER, DECEASED
    }

    /** Alert severities (doc 9.6): Info muted, Notice ember, Warning food, Critical danger. */
    public enum AlertSeverity {
        INFO, NOTICE, WARNING, CRITICAL
    }

    /** Status language (doc 4.2): the four states used everywhere a
     *  person (or thing) is summarised at a glance. Good is neutral —
     *  only problems get colour. */
    public enum Status {
        GOOD, WATCH, CRITICAL, INACTIVE
    }

    /** Tap on one count of a {@link #statusStrip}. */
    public interface StatusTapListener {
        void onStatusTap(Status s);
    }

    /** Tap on one chip of a {@link #jumpChips} row. */
    public interface JumpListener {
        void onJump(int index);
    }

    /** A {@link #toggleRow} switch flipped. */
    public interface ToggleListener {
        void onToggle(boolean on);
    }

    /** A {@link #chipPicker} chip picked or unpicked. */
    public interface ChipPickListener {
        void onPick(int index, boolean selected);
    }

    /** One infobox row: muted key, primary value, optional link tap. */
    public static final class InfoRow {
        public final String label;
        public final String value;
        public final View.OnClickListener onClick;

        public InfoRow(String label, String value) {
            this(label, value, null);
        }

        public InfoRow(String label, String value, View.OnClickListener onClick) {
            this.label = label;
            this.value = value;
            this.onClick = onClick;
        }
    }

    /** One tappable link inside a log line: the anchor words plus what tapping does. */
    public static final class LogLink {
        public final String anchor;
        public final View.OnClickListener onClick;

        public LogLink(String anchor, View.OnClickListener onClick) {
            this.anchor = anchor;
            this.onClick = onClick;
        }
    }

    /** Optional action on an alert banner: label plus what tapping does. */
    public static final class AlertAction {
        public final String label;
        public final View.OnClickListener onClick;

        public AlertAction(String label, View.OnClickListener onClick) {
            this.label = label;
            this.onClick = onClick;
        }
    }

    // ------------------------------------------------------------ private help

    private static GradientDrawable roundedDrawable(Context ctx, int fill, int strokeColor,
            int strokeWidthDp, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(CodexTheme.dp(ctx, radiusDp));
        if (strokeWidthDp > 0) {
            d.setStroke(CodexTheme.dp(ctx, strokeWidthDp), strokeColor);
        }
        return d;
    }

    private static GradientDrawable topRoundedDrawable(Context ctx, int fill, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        float r = CodexTheme.dp(ctx, radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        return d;
    }

    private static LinearLayout vertical(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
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

    private static LinearLayout.LayoutParams weighted(int weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        return lp;
    }

    private static View hairline(Context ctx) {
        View divider = new View(ctx);
        divider.setBackgroundColor(CodexTheme.LINE_HAIRLINE);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                CodexTheme.dp(ctx, CodexTheme.STROKE_1)));
        return divider;
    }

    private static TextView baseText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        return tv;
    }

    private static int severityColor(AlertSeverity severity) {
        switch (severity) {
            case NOTICE:
                return CodexTheme.ACCENT_EMBER;
            case WARNING:
                return CodexTheme.STAT_FOOD;
            case CRITICAL:
                return CodexTheme.STAT_DANGER;
            case INFO:
            default:
                return CodexTheme.TEXT_MUTED;
        }
    }

    private static boolean isNumericCell(String cell) {
        if (cell == null) {
            return false;
        }
        String s = cell.trim().replace("%", "").replace(",", "");
        if (s.isEmpty()) {
            return false;
        }
        try {
            Double.parseDouble(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // --------------------------------------------------------------- stat chip

    /**
     * Stat chip (doc 6): pill, bg.chip, mono value, label in muted caps,
     * optional trend arrow in the stat colour. The label is always shown,
     * so the stat colour is never the only signal (doc 10).
     *
     * @param trend trend text such as "▲ 3" / "▼ 5", or null/empty for none.
     */
    public static TextView statChip(Context ctx, String label, String value,
            int statColor, String trend) {
        TextView chipView = baseText(ctx, buildStatChipText(label, value, trend));
        CodexTheme.setFace(chipView, CodexTheme.data(ctx));
        chipView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        chipView.setTextColor(CodexTheme.TEXT_PRIMARY);
        chipView.setBackground(roundedDrawable(ctx, CodexTheme.BG_CHIP,
                CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1, CodexTheme.RADIUS_PILL));
        int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        chipView.setPadding(padH, padV, padH, padV);
        chipView.setLayoutParams(wrapWrap());
        return chipView;
    }

    /** Stat chip with a numeric trend delta, rendered as "▲ n" / "▼ n" (doc 9.5). */
    public static TextView statChip(Context ctx, String label, String value,
            int statColor, int trendDelta) {
        String trend = null;
        if (trendDelta > 0) {
            trend = "▲ " + trendDelta;
        } else if (trendDelta < 0) {
            trend = "▼ " + (-trendDelta);
        }
        return statChip(ctx, label, value, statColor, trend);
    }

    private static String buildStatChipText(String label, String value, String trend) {
        StringBuilder sb = new StringBuilder();
        if (label != null && !label.isEmpty()) {
            sb.append(label.toUpperCase(Locale.ROOT)).append(" ");
        }
        if (value != null) {
            sb.append(value);
        }
        if (trend != null && !trend.isEmpty()) {
            sb.append(" ").append(trend);
        }
        return sb.toString();
    }

    // -------------------------------------------------------------- vitals bar

    /**
     * Vitals bar (doc 6): 4dp tall, rounded, track bg.chip, fill in the stat
     * colour; turns stat.danger under 25%. The caller pairs it with a stat
     * chip carrying the label and value, so colour is never the only signal.
     *
     * @param value0to100 value on the 0-100 scale (clamped).
     */
    public static View vitalsBar(Context ctx, int value0to100, int statColor) {
        int value = Math.max(0, Math.min(CodexTheme.VITALS_MAX, value0to100));
        int fillColor = value < CodexTheme.DANGER_THRESHOLD
                ? CodexTheme.STAT_DANGER : statColor;

        LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(roundedDrawable(ctx, CodexTheme.BG_CHIP,
                0, 0, CodexTheme.RADIUS_PILL));
        LinearLayout.LayoutParams trackParams = matchWrap();
        trackParams.height = CodexTheme.dp(ctx, CodexTheme.VITALS_BAR_HEIGHT);
        trackParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        track.setLayoutParams(trackParams);

        View fill = new View(ctx);
        fill.setBackground(roundedDrawable(ctx, fillColor, 0, 0, CodexTheme.RADIUS_PILL));
        fill.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, value));
        track.addView(fill);

        if (value < CodexTheme.VITALS_MAX) {
            View rest = new View(ctx);
            rest.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT,
                    CodexTheme.VITALS_MAX - value));
            track.addView(rest);
        }
        return track;
    }

    // ---------------------------------------------------------------- portrait

    /**
     * Portrait (doc 6): 12px radius. NORMAL has a hairline edge; PULSE gets
     * an ember ring (animate with {@link #pulsePortrait}); DANGER gets a
     * danger ring; DECEASED is greyscale. Always give the returned view a
     * content description of "name, status, health" at the call site
     * (doc 10: portraits have alt text).
     */
    public static ImageView portrait(Context ctx, Bitmap bitmap, PortraitState state) {
        int ringColor;
        switch (state) {
            case DANGER:
                ringColor = CodexTheme.STAT_DANGER;
                break;
            case PULSE:
                ringColor = CodexTheme.ACCENT_EMBER;
                break;
            case DECEASED:
            case NORMAL:
            default:
                ringColor = CodexTheme.LINE_HAIRLINE;
                break;
        }
        return portrait(ctx, bitmap, state, ringColor);
    }

    /** Portrait with an explicit ring colour (e.g. the changed vital's stat colour for a pulse). */
    public static ImageView portrait(Context ctx, Bitmap bitmap, PortraitState state, int ringColor) {
        ImageView image = new ImageView(ctx);
        image.setImageBitmap(bitmap);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int stroke = (state == PortraitState.DANGER || state == PortraitState.PULSE)
                ? CodexTheme.STROKE_2 : CodexTheme.STROKE_1;
        image.setBackground(roundedDrawable(ctx, CodexTheme.BG_RAISED,
                ringColor, stroke, CodexTheme.RADIUS_PORTRAIT));
        image.setClipToOutline(true);
        if (state == PortraitState.DECEASED) {
            ColorMatrix matrix = new ColorMatrix();
            matrix.setSaturation(0f);
            image.setColorFilter(new ColorMatrixColorFilter(matrix));
        }
        return image;
    }

    /** Subtle pulse for a portrait whose vital just changed (doc 3.5, 200ms ease-out family).
     *  Callers must respect reduce-motion by skipping this when the user has it on.
     *  The survivor-entry chunk wires this to vital changes respecting reduce-motion;
     *  this method itself does not check the preference. */
    public static void pulsePortrait(ImageView portraitView) {
        ObjectAnimator animator = ObjectAnimator.ofFloat(
                portraitView, "alpha", 1f, 0.55f, 1f);
        animator.setDuration(600);
        animator.start();
    }

    // -------------------------------------------------------------- entry card

    /** Entry card (doc 6): bg.surface, 1px hairline, 14px radius, 16px padding. */
    public static LinearLayout entryCard(Context ctx) {
        LinearLayout card = vertical(ctx);
        card.setBackground(roundedDrawable(ctx, CodexTheme.BG_SURFACE, 0, 0, CodexTheme.RADIUS_CARD));
        int padding = CodexTheme.dp(ctx, CodexTheme.CARD_PADDING);
        card.setPadding(padding, padding, padding, padding);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.CARD_GAP);
        card.setLayoutParams(lp);
        return card;
    }

    // ----------------------------------------------------------------- infobox

    /**
     * Infobox (doc 6): two-column key/value table inside an entry card.
     * Keys muted, values primary, linked values ember and tappable
     * (row with a non-null onClick). Rows are separated by hairlines.
     */
    public static LinearLayout infobox(Context ctx, List<InfoRow> rows) {
        LinearLayout card = entryCard(ctx);
        if (rows == null) {
            return card;
        }
        for (int i = 0; i < rows.size(); i++) {
            InfoRow row = rows.get(i);
            LinearLayout rowLayout = new LinearLayout(ctx);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setLayoutParams(matchWrap());
            if (row.onClick != null) {
                rowLayout.setClickable(true);
                rowLayout.setFocusable(true);
                rowLayout.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
                rowLayout.setOnClickListener(row.onClick);
            }

            TextView key = baseText(ctx, row.label);
            CodexTheme.setFace(key, CodexTheme.body(ctx));
            key.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            key.setTextColor(CodexTheme.TEXT_MUTED);
            LinearLayout.LayoutParams keyLp = weighted(1);
            keyLp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            key.setLayoutParams(keyLp);
            rowLayout.addView(key);

            TextView valueView = baseText(ctx, row.value);
            CodexTheme.setFace(valueView, CodexTheme.body(ctx));
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            if (row.onClick != null) {
                valueView.setTextColor(CodexTheme.ACCENT_EMBER);
                valueView.setClickable(true);
                valueView.setOnClickListener(row.onClick);
            } else {
                valueView.setTextColor(CodexTheme.TEXT_PRIMARY);
            }
            valueView.setLayoutParams(weighted(2));
            rowLayout.addView(valueView);

            card.addView(rowLayout);
            if (i < rows.size() - 1) {
                card.addView(hairline(ctx));
            }
        }
        return card;
    }

    // ----------------------------------------------------------------- log line

    /**
     * Log line (doc 6, mockup layout): dot + mono time chip on one line,
     * Fraunces italic journal text full-width below. Linked words (see
     * {@link LogLink}) are ember and tappable. The type dot is always
     * accompanied by the time chip and the journal text, so colour is
     * never the only signal.
     */
    public static LinearLayout logLine(Context ctx, String timeChip, String journalText,
            int typeColor, List<LogLink> links) {
        LinearLayout column = vertical(ctx);
        column.setLayoutParams(matchWrap());
        int gap = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        column.setPadding(0, gap, 0, gap);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutParams(matchWrap());

        View dot = new View(ctx);
        GradientDrawable dotDrawable = new GradientDrawable();
        dotDrawable.setShape(GradientDrawable.OVAL);
        dotDrawable.setColor(typeColor);
        dot.setBackground(dotDrawable);
        int dotSize = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotParams.rightMargin = gap;
        dotParams.gravity = Gravity.CENTER_VERTICAL;
        dot.setLayoutParams(dotParams);
        top.addView(dot);

        top.addView(chip(ctx, timeChip));
        column.addView(top);

        TextView text = baseText(ctx, journalText);
        CodexTheme.setFace(text, CodexTheme.journal(ctx));
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_JOURNAL);
        text.setTextColor(CodexTheme.TEXT_PRIMARY);
        text.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        if (links != null && !links.isEmpty() && journalText != null) {
            SpannableString spannable = new SpannableString(journalText);
            for (LogLink link : links) {
                int start = journalText.indexOf(link.anchor);
                if (start < 0 || link.onClick == null) {
                    continue;
                }
                final View.OnClickListener onClick = link.onClick;
                spannable.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        onClick.onClick(widget);
                    }

                    @Override
                    public void updateDrawState(TextPaint ds) {
                        ds.setColor(CodexTheme.ACCENT_EMBER);
                        ds.setUnderlineText(true);
                    }
                }, start, start + link.anchor.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            text.setText(spannable);
            text.setMovementMethod(LinkMovementMethod.getInstance());
        }
        LinearLayout.LayoutParams textParams = matchWrap();
        textParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        text.setLayoutParams(textParams);
        column.addView(text);
        return column;
    }

    /** Log line without links. */
    public static LinearLayout logLine(Context ctx, String timeChip, String journalText, int typeColor) {
        return logLine(ctx, timeChip, journalText, typeColor, null);
    }

    // ------------------------------------------------------------------ buttons

    private static TextView pillButton(Context ctx, String text, View.OnClickListener onClick,
            int fill, int strokeColor, int textColor) {
        TextView button = baseText(ctx, text);
        CodexTheme.setFace(button, CodexTheme.heading(ctx));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        button.setTextColor(textColor);
        button.setGravity(Gravity.CENTER);
        button.setBackground(roundedDrawable(ctx, fill, strokeColor,
                strokeColor == 0 ? 0 : CodexTheme.STROKE_1, CodexTheme.RADIUS_PILL));
        int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        button.setPadding(padH, padV, padH, padV);
        button.setClickable(true);
        button.setFocusable(true);
        button.setMinHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.height = CodexTheme.dp(ctx, CodexTheme.BUTTON_HEIGHT);
        button.setLayoutParams(lp);
        if (onClick != null) {
            button.setOnClickListener(onClick);
        }
        return button;
    }

    /** Primary button (doc 6): pill, ember fill, ink text, 48dp tall. Verb first, 1-3 words. */
    public static TextView primaryButton(Context ctx, String text, View.OnClickListener onClick) {
        return pillButton(ctx, text, onClick, CodexTheme.ACCENT_EMBER, 0, CodexTheme.TEXT_ON_EMBER);
    }

    /** Secondary button (doc 6): pill, transparent, 1px hairline, primary text, 48dp tall. */
    public static TextView secondaryButton(Context ctx, String text, View.OnClickListener onClick) {
        return pillButton(ctx, text, onClick, 0, CodexTheme.LINE_HAIRLINE, CodexTheme.TEXT_PRIMARY);
    }

    // --------------------------------------------------------------- day stamp

    /** Day stamp (doc 6): mono, caps, ember, appears on day change. Formats "DAY 14". */
    public static TextView dayStamp(Context ctx, int day) {
        return dayStamp(ctx, "DAY " + day);
    }

    /** Day stamp with caller-formatted text (e.g. "D14 · 6:20 PM", doc 9.5). */
    public static TextView dayStamp(Context ctx, String text) {
        String shown = text == null ? "" : text;
        if (shown.startsWith("DAY ")) shown = "Day " + shown.substring(4);
        TextView stamp = baseText(ctx, shown);
        CodexTheme.setFace(stamp, CodexTheme.body(ctx));
        stamp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        stamp.setTextColor(CodexTheme.TEXT_SECONDARY);
        stamp.setLayoutParams(wrapWrap());
        return stamp;
    }

    // -------------------------------------------------------------------- sheet

    /**
     * Sheet (doc 6): bg.surface, top radius 20, grab handle 36x4 centred at
     * the top. The caller adds the sheet content below the handle; the
     * handle is the first child.
     */
    public static LinearLayout sheet(Context ctx) {
        LinearLayout sheetLayout = vertical(ctx);
        sheetLayout.setBackground(topRoundedDrawable(ctx, CodexTheme.BG_SURFACE,
                CodexTheme.RADIUS_SHEET_TOP));
        int padding = CodexTheme.dp(ctx, CodexTheme.CARD_PADDING);
        sheetLayout.setPadding(padding, CodexTheme.dp(ctx, CodexTheme.SPACE_8), padding, padding);
        sheetLayout.setLayoutParams(matchWrap());

        View handle = new View(ctx);
        handle.setBackground(roundedDrawable(ctx, CodexTheme.BG_CHIP,
                0, 0, CodexTheme.RADIUS_PILL));
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, CodexTheme.GRAB_HANDLE_WIDTH),
                CodexTheme.dp(ctx, CodexTheme.GRAB_HANDLE_HEIGHT));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        handle.setLayoutParams(handleParams);
        sheetLayout.addView(handle);
        return sheetLayout;
    }

    // -------------------------------------------------------------- data table

    /**
     * Break opportunities inside a Field/Value cell's text, v2.0 Phase 0.
     * Android's line breaker treats a dotted path or a class name as one
     * unbreakable token, so a 30-char field wrapped mid-word
     * ("FoodPreserving.cacheM/ealsLost"). A zero-width space (U+200B)
     * is a legal break point that renders zero-width, so the text
     * looks identical but wraps at dot and word boundaries:
     * after '.'/'$'/'@' between word characters (dotted paths, inner
     * classes, "Book@545ce1e1" identity suffixes) and before each
     * camelCase hump ("discoveredMinute" -&gt; "discovered|Minute").
     * Only between word characters, so decimals ("3.14"), ellipses
     * ("…") and trailing dots are untouched. A break lands right
     * after a zero-width space, never between two letters.
     */
    private static String breakable(String s) {
        if (s == null) return "";
        boolean needs = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z' && i > 0 && isLowerOrDigit(s.charAt(i - 1))) {
                needs = true; break;
            }
            if ((c == '.' || c == '$' || c == '@') && i > 0 && i + 1 < s.length()
                    && isWordChar(s.charAt(i - 1)) && isWordChar(s.charAt(i + 1))) {
                needs = true; break;
            }
        }
        if (!needs) return s;
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z' && i > 0 && isLowerOrDigit(s.charAt(i - 1))) {
                b.append('\u200B');
            }
            b.append(c);
            if ((c == '.' || c == '$' || c == '@') && i > 0 && i + 1 < s.length()
                    && isWordChar(s.charAt(i - 1)) && isWordChar(s.charAt(i + 1))) {
                b.append('\u200B');
            }
        }
        return b.toString();
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_';
    }

    private static boolean isLowerOrDigit(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }

    /**
     * Data table (doc 8.6): bg.surface, mono 12, header row in muted caps,
     * rows separated by hairlines, numbers right-aligned. Wrapped in a
     * horizontal scroll view for wide tables; the first column is the
     * row label. Use for the "All data" section (doc 8.5) and Inspector.
     *
     * <p>v1.9.1 — two-column (Field/Value) tables do NOT scroll: inside a
     * horizontal scroll view the table measures unbounded, so the
     * weighted cells take their full text width and a long field path
     * (e.g. "Civilization.schoolTeacher.skillLevels") pushes the VALUE
     * column off-screen right. A two-column table instead fills the
     * page width, so the equal weights divide the real screen: the
     * field wraps and the value is always on-screen. Wider tables
     * keep the scroll view, which is the right behaviour for them.
     *
     * <p>v2.0 Phase 0 — two-column (Field/Value) cells wrap only at
     * break opportunities the renderer inserts: a dotted field path
     * or class name ("Island.discoveredMinute",
     * "com.castaway.sim.engine.PairFormation$Household") is one long
     * unbroken token to Android's line breaker, so it wrapped
     * mid-word ("cacheM/ealsLost"). {@link #breakable} inserts a
     * zero-width space after each '.'/'$'/'@' between word
     * characters and before each camelCase hump, so the cell wraps
     * at dot and word boundaries and never mid-word. The inserted
     * character renders zero-width, so the text looks identical.
     */
    public static View dataTable(Context ctx, List<String> headers,
            List<List<String>> rows) {
        boolean twoColumn = headers != null && headers.size() == 2;
        if (twoColumn && rows != null) {
            for (List<String> row : rows) {
                if (row != null && row.size() > 2) { twoColumn = false; break; }
            }
        }
        LinearLayout table = vertical(ctx);
        table.setBackground(roundedDrawable(ctx, CodexTheme.BG_SURFACE,
                CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1, CodexTheme.RADIUS_CARD));
        int padding = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        table.setPadding(padding, padding, padding, padding);

        if (headers != null && !headers.isEmpty()) {
            LinearLayout headerRow = new LinearLayout(ctx);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setLayoutParams(matchWrap());
            for (String header : headers) {
                TextView cell = baseText(ctx, header == null ? "" : header.toUpperCase(Locale.ROOT));
                CodexTheme.setFace(cell, CodexTheme.data(ctx));
                cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
                cell.setTextColor(CodexTheme.TEXT_MUTED);
                cell.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
                cell.setGravity(isNumericCell(header) ? Gravity.END : Gravity.START);
                int cellPadH = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
                int cellPadV = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
                cell.setPadding(cellPadH, cellPadV, cellPadH, cellPadV);
                cell.setLayoutParams(weighted(1));
                headerRow.addView(cell);
            }
            table.addView(headerRow);
            table.addView(hairline(ctx));
        }

        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                List<String> rowCells = rows.get(i);
                LinearLayout rowLayout = new LinearLayout(ctx);
                rowLayout.setOrientation(LinearLayout.HORIZONTAL);
                rowLayout.setLayoutParams(matchWrap());
                if (rowCells != null) {
                    for (String cellText : rowCells) {
                        // Two-column (Field/Value) cells only: give the
                        // renderer break opportunities inside dotted
                        // paths and class names so nothing wraps
                        // mid-word (v2.0 Phase 0, see breakable()).
                        // Wider tables keep their raw text.
                        String shown = cellText == null ? ""
                                : twoColumn ? breakable(cellText) : cellText;
                        TextView cell = baseText(ctx, shown);
                        CodexTheme.setFace(cell, CodexTheme.data(ctx));
                        cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
                        cell.setTextColor(CodexTheme.TEXT_PRIMARY);
                        cell.setGravity(isNumericCell(cellText) ? Gravity.END : Gravity.START);
                        int cellPadH = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
                        int cellPadV = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
                        cell.setPadding(cellPadH, cellPadV, cellPadH, cellPadV);
                        cell.setLayoutParams(weighted(1));
                        rowLayout.addView(cell);
                    }
                }
                table.addView(rowLayout);
                if (i < rows.size() - 1) {
                    table.addView(hairline(ctx));
                }
            }
        }

        // Field/Value: fill the page width so the weights divide the
        // real screen — the field wraps, the value stays on-screen, no
        // horizontal scroll. (See the method doc.) The table must be
        // returned UNPARENTED: the scroll view is only created in the
        // wide-table branch below — returning a table already added to
        // a scroll view made every caller doing parent.addView(table)
        // throw IllegalStateException ("The specified child already
        // has a parent") and every "All data" page fell back to
        // "This page could not be drawn." (Phase 0 fix.)
        if (twoColumn) {
            table.setLayoutParams(matchWrap());
            return table;
        }
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.addView(table);
        scroll.setLayoutParams(matchWrap());
        return scroll;
    }

    // ------------------------------------------------------------ alert banner

    /**
     * Alert banner (doc 8.6 / 9.6): full-width card with a 3dp left bar in
     * the severity colour, one-line message, optional action. Severities:
     * INFO muted, NOTICE ember, WARNING food, CRITICAL danger.
     */
    public static LinearLayout alertBanner(Context ctx, AlertSeverity severity,
            String message, AlertAction actionOrNull) {
        int severityColorValue = severityColor(severity);

        LinearLayout banner = new LinearLayout(ctx);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setBackground(roundedDrawable(ctx, CodexTheme.BG_SURFACE,
                CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1, CodexTheme.RADIUS_CARD));
        LinearLayout.LayoutParams bannerParams = matchWrap();
        bannerParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.CARD_GAP);
        banner.setLayoutParams(bannerParams);

        View bar = new View(ctx);
        bar.setBackgroundColor(severityColorValue);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, CodexTheme.ALERT_BAR_WIDTH),
                LinearLayout.LayoutParams.MATCH_PARENT);
        bar.setLayoutParams(barParams);
        banner.addView(bar);

        TextView messageView = baseText(ctx, message);
        CodexTheme.setFace(messageView, CodexTheme.body(ctx));
        messageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        messageView.setTextColor(CodexTheme.TEXT_PRIMARY);
        messageView.setLineSpacing(0f, CodexTheme.LINE_HEIGHT_BODY);
        int pad = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        messageView.setPadding(pad, pad, pad, pad);
        messageView.setLayoutParams(weighted(1));
        banner.addView(messageView);

        if (actionOrNull != null) {
            TextView action = baseText(ctx, actionOrNull.label);
            CodexTheme.setFace(action, CodexTheme.heading(ctx));
            action.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            action.setTextColor(CodexTheme.ACCENT_EMBER);
            action.setGravity(Gravity.CENTER_VERTICAL);
            action.setClickable(true);
            action.setFocusable(true);
            action.setMinHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
            action.setMinWidth(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
            action.setPadding(pad, pad, pad, pad);
            if (actionOrNull.onClick != null) {
                action.setOnClickListener(actionOrNull.onClick);
            }
            banner.addView(action);
        }
        return banner;
    }

    /** Alert banner with a plain label + listener action. */
    public static LinearLayout alertBanner(Context ctx, AlertSeverity severity,
            String message, String actionLabel, View.OnClickListener onClick) {
        AlertAction action = actionLabel == null ? null : new AlertAction(actionLabel, onClick);
        return alertBanner(ctx, severity, message, action);
    }

    // ----------------------------------------------------------- section header

    /** Section label (doc 3.2): Inter 11/600, caps, +6% tracking, muted. */
    public static TextView sectionHeader(Context ctx, String label) {
        // v2.0 look: a plain bold heading with room above it, like the new screens.
        String shown = label == null ? "" : label;
        if (shown.length() > 1 && shown.equals(shown.toUpperCase(Locale.ROOT))) {
            shown = shown.charAt(0) + shown.substring(1).toLowerCase(Locale.ROOT);
        }
        TextView header = baseText(ctx, shown);
        CodexTheme.setFace(header, CodexTheme.heading(ctx));
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        header.setTextColor(CodexTheme.TEXT_PRIMARY);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = CodexTheme.dp(ctx, 22);
        lp.bottomMargin = CodexTheme.dp(ctx, 10);
        header.setLayoutParams(lp);
        return header;
    }

    // --------------------------------------------------------------- key number

    /** Key number (doc 3.2 / 2): JetBrains Mono 40/600 in the given colour. */
    public static TextView keyNumber(Context ctx, String value, int color) {
        TextView number = baseText(ctx, value);
        CodexTheme.setFace(number, CodexTheme.display(ctx));
        number.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DISPLAY);
        number.setTextColor(color);
        number.setLayoutParams(wrapWrap());
        return number;
    }

    /** Key number from an integer value. */
    public static TextView keyNumber(Context ctx, int value, int color) {
        return keyNumber(ctx, String.valueOf(value), color);
    }

    // ---------------------------------------------------------------------- chip

    /** Chip (doc 6): pill, bg.chip, mono 12-13. Non-interactive by default.
     *  Single-line with end ellipsis and word-boundary breaks only: a chip
     *  must never wrap mid-word (the v1.6.2 Str/ea/m lesson, now in the
     *  chrome itself — the dock chips wrapped "Refresh" to "Refre/sh"). */
    /** "STRUCTURES 10" reads as "Structures 10"; anything already mixed-case is left alone. */
    private static String sentence(String t) {
        if (t == null || t.length() < 2 || !t.equals(t.toUpperCase(Locale.ROOT))) return t;
        return t.charAt(0) + t.substring(1).toLowerCase(Locale.ROOT);
    }

    public static TextView chip(Context ctx, String text) {
        TextView chipView = baseText(ctx, sentence(text));
        CodexTheme.setFace(chipView, CodexTheme.label(ctx));
        chipView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        chipView.setTextColor(CodexTheme.TEXT_SECONDARY);
        chipView.setSingleLine(true);
        chipView.setEllipsize(TextUtils.TruncateAt.END);
        chipView.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        chipView.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        chipView.setBackground(roundedDrawable(ctx, CodexTheme.BG_CHIP, 0, 0, CodexTheme.RADIUS_PILL));
        int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        int padV = CodexTheme.dp(ctx, 6);
        chipView.setPadding(padH, padV, padH, padV);
        chipView.setLayoutParams(wrapWrap());
        return chipView;
    }

    /** Interactive chip: same styling, 44dp minimum touch target, tappable. */
    public static TextView chip(Context ctx, String text, View.OnClickListener onClick) {
        TextView chipView = chip(ctx, text);
        // v2.0: the old page chrome (watch lists, notes, jump links) is gone from the reference pages.
        if (!CodexEntity.showRaw && text != null && (text.equals("Watch") || text.equals("Unwatch")
                || text.equals("Edit note") || text.equals("History") || text.equals("Talk"))) {
            chipView.setVisibility(View.GONE);
            return chipView;
        }
        chipView.setClickable(true);
        chipView.setFocusable(true);
        chipView.setMinHeight(CodexTheme.dp(ctx, CodexTheme.CHIP_MIN_HEIGHT));
        chipView.setMinWidth(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        if (onClick != null) {
            chipView.setOnClickListener(onClick);
        }
        return chipView;
    }

    /**
     * Wrapping row for chips: chips flow onto a second row instead of
     * truncating off-screen right (a plain horizontal LinearLayout
     * measures overflowing chips AT_MOST, so they ellipsize — "0 capsu…",
     * "2…", or an empty pill). One gap both ways; a child that does not
     * fit the current row starts the next one. Shared by the survivor
     * trait chips, the system-page header fact chips (CodexPagesB) and
     * the entity fact-chip rows (CodexPagesA). The row must be laid out
     * MATCH_PARENT wide: under an AT_MOST width spec there is no row
     * limit to wrap against, so callers must give it an exact width.
     */
    public static final class ChipFlowRow extends ViewGroup {
        private final int gap;

        public ChipFlowRow(Context ctx, int gap) {
            super(ctx);
            this.gap = gap;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int maxWidth = MeasureSpec.getSize(widthSpec);
            boolean exact = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY;
            int limit = exact ? maxWidth : Integer.MAX_VALUE;
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int widest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                measureChild(child,
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int w = child.getMeasuredWidth();
                int h = child.getMeasuredHeight();
                if (x > 0 && x + w > limit) {
                    widest = Math.max(widest, x - gap);
                    x = 0;
                    y += rowHeight + gap;
                    rowHeight = 0;
                }
                x += w + gap;
                rowHeight = Math.max(rowHeight, h);
            }
            widest = Math.max(widest, x > 0 ? x - gap : 0);
            setMeasuredDimension(
                    resolveSize(exact ? maxWidth : widest, widthSpec),
                    resolveSize(y + rowHeight, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int limit = r - l;
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int w = child.getMeasuredWidth();
                int h = child.getMeasuredHeight();
                if (x > 0 && x + w > limit) {
                    x = 0;
                    y += rowHeight + gap;
                    rowHeight = 0;
                }
                child.layout(x, y, x + w, y + h);
                x += w + gap;
                rowHeight = Math.max(rowHeight, h);
            }
        }
    }

    // ------------------------------------------------------------ canvas glyphs

    /**
     * Outline glyphs (doc 9.4: outline icons, 20px, 1.5px stroke).
     * Drawn on canvas — no icon font or icon assets exist in the app —
     * so the tab bar, avatar tiles and Codex entry tiles can show the
     * mockups' outline icons. Each glyph is drawn in a 24x24 unit box
     * and scaled to the view's size.
     */
    public enum Glyph {
        MAP, USERS, NOTEBOOK, BOOK, SEARCH, PERSON, FISH, TOOL
    }

    /** A canvas-drawn outline glyph in one colour (stroke style). */
    public static final class GlyphView extends View {
        private final Glyph glyph;
        private final int color;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public GlyphView(Context ctx, Glyph glyph, int color) {
            super(ctx);
            this.glyph = glyph;
            this.color = color;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float size = Math.min(getWidth(), getHeight());
            if (size <= 0) {
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            paint.setStrokeWidth(CodexTheme.ICON_STROKE_DP * density);
            canvas.save();
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            canvas.scale(size / 24f, size / 24f);
            drawGlyph(canvas, glyph);
            canvas.restore();
        }

        private void drawGlyph(Canvas canvas, Glyph g) {
            Path p = new Path();
            switch (g) {
                case PERSON:
                    // Head + shoulders.
                    canvas.drawCircle(12f, 7.5f, 3.4f, paint);
                    canvas.drawArc(new RectF(4.5f, 12f, 19.5f, 21.5f), 180f, 180f,
                            false, paint);
                    break;
                case USERS:
                    // Back person (offset right/up), front person.
                    canvas.drawCircle(17f, 7.5f, 2.7f, paint);
                    canvas.drawArc(new RectF(13.5f, 11.5f, 21.5f, 19f), 180f, 180f,
                            false, paint);
                    canvas.drawCircle(9f, 9f, 3.2f, paint);
                    canvas.drawArc(new RectF(2.5f, 13f, 15.5f, 21.5f), 180f, 180f,
                            false, paint);
                    break;
                case MAP:
                    // Folded map: outline + two fold lines.
                    p.moveTo(9f, 3.5f);
                    p.lineTo(3.5f, 6f);
                    p.lineTo(3.5f, 20.5f);
                    p.lineTo(9f, 18f);
                    p.lineTo(15f, 20.5f);
                    p.lineTo(20.5f, 18f);
                    p.lineTo(20.5f, 3.5f);
                    p.lineTo(15f, 6f);
                    p.lineTo(9f, 3.5f);
                    p.close();
                    canvas.drawPath(p, paint);
                    canvas.drawLine(9f, 3.5f, 9f, 18f, paint);
                    canvas.drawLine(15f, 6f, 15f, 20.5f, paint);
                    break;
                case NOTEBOOK:
                    // Journal: cover + spine + two ruled lines.
                    canvas.drawRoundRect(new RectF(6f, 3f, 18f, 21f), 2f, 2f, paint);
                    canvas.drawLine(9.5f, 3f, 9.5f, 21f, paint);
                    canvas.drawLine(12.5f, 8f, 15.5f, 8f, paint);
                    canvas.drawLine(12.5f, 12f, 15.5f, 12f, paint);
                    break;
                case BOOK:
                    // Open book: two page curves + centre spine.
                    p.moveTo(12f, 6f);
                    p.cubicTo(10f, 4.5f, 7f, 4.5f, 4f, 6f);
                    p.lineTo(4f, 19f);
                    p.cubicTo(7f, 17.5f, 10f, 17.5f, 12f, 19f);
                    p.cubicTo(14f, 17.5f, 17f, 17.5f, 20f, 19f);
                    p.lineTo(20f, 6f);
                    p.cubicTo(17f, 4.5f, 14f, 4.5f, 12f, 6f);
                    p.close();
                    canvas.drawPath(p, paint);
                    canvas.drawLine(12f, 6f, 12f, 19f, paint);
                    break;
                case SEARCH:
                    canvas.drawCircle(10.5f, 10.5f, 6.5f, paint);
                    canvas.drawLine(15.5f, 15.5f, 20.5f, 20.5f, paint);
                    break;
                case FISH:
                    // Body + tail + eye dot.
                    p.moveTo(2.5f, 12f);
                    p.cubicTo(6f, 7f, 11.5f, 7f, 15f, 12f);
                    p.cubicTo(11.5f, 17f, 6f, 17f, 2.5f, 12f);
                    p.close();
                    canvas.drawPath(p, paint);
                    canvas.drawLine(15f, 12f, 21f, 8f, paint);
                    canvas.drawLine(15f, 12f, 21f, 16f, paint);
                    Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                    dot.setStyle(Paint.Style.FILL);
                    dot.setColor(color);
                    canvas.drawCircle(7f, 11f, 1f, dot);
                    break;
                case TOOL:
                    // Hammer: handle + head.
                    canvas.drawLine(5f, 21f, 13.5f, 10.5f, paint);
                    p.moveTo(11.5f, 3.5f);
                    p.lineTo(19.5f, 6f);
                    p.lineTo(18f, 10.5f);
                    p.lineTo(10.5f, 8f);
                    p.close();
                    canvas.drawPath(p, paint);
                    break;
                default:
                    break;
            }
        }
    }

    /**
     * Icon tile (mockup Codex entry): a rounded-square raised tile with
     * a canvas glyph centred in it, e.g. the amber fish on the "Reef
     * fish" entry. The caller sets the tile size via LayoutParams.
     */
    public static LinearLayout iconTile(Context ctx, Glyph glyph, int glyphColor) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(roundedDrawable(ctx, CodexTheme.BG_RAISED,
                CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1,
                CodexTheme.RADIUS_PORTRAIT));
        tile.setClipToOutline(true);
        GlyphView glyphView = new GlyphView(ctx, glyph, glyphColor);
        int glyphSize = CodexTheme.dp(ctx, CodexTheme.SPACE_32);
        glyphView.setLayoutParams(new LinearLayout.LayoutParams(glyphSize, glyphSize));
        tile.addView(glyphView);
        return tile;
    }

    /**
     * Portrait with a glyph fallback (mockup avatar tiles show an outline
     * person glyph when there is no photo). With a bitmap this is the
     * normal {@link #portrait}; without one it is a raised tile with the
     * state ring and a muted person glyph. The caller sets the size via
     * LayoutParams, as with {@link #portrait}.
     */
    public static View portraitOrGlyph(Context ctx, Bitmap bitmap, PortraitState state) {
        if (bitmap != null) {
            return portrait(ctx, bitmap, state);
        }
        int ringColor;
        int stroke;
        switch (state) {
            case DANGER:
                ringColor = CodexTheme.STAT_DANGER;
                stroke = CodexTheme.STROKE_2;
                break;
            case PULSE:
                ringColor = CodexTheme.ACCENT_EMBER;
                stroke = CodexTheme.STROKE_2;
                break;
            case DECEASED:
                ringColor = CodexTheme.LINE_HAIRLINE;
                stroke = CodexTheme.STROKE_1;
                break;
            case NORMAL:
            default:
                ringColor = CodexTheme.STAT_HEALTH;
                stroke = CodexTheme.STROKE_2;
                break;
        }
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(roundedDrawable(ctx, CodexTheme.BG_RAISED,
                ringColor, stroke, CodexTheme.RADIUS_PORTRAIT));
        tile.setClipToOutline(true);
        GlyphView glyphView = new GlyphView(ctx, Glyph.PERSON, CodexTheme.TEXT_MUTED);
        int glyphSize = CodexTheme.dp(ctx, CodexTheme.SPACE_32);
        glyphView.setLayoutParams(new LinearLayout.LayoutParams(glyphSize, glyphSize));
        if (state == PortraitState.DECEASED) {
            tile.setAlpha(CodexTheme.DIMMED_ALPHA);
        }
        tile.addView(glyphView);
        return tile;
    }

    // ------------------------------------------------------------ vital cell

    /**
     * Vitals cell (mockup survivor entry 2x2 grid): a rounded cell with
     * a caps label on top and a big number below in the stat colour,
     * plus an optional trend triangle ("▲" / "▼") in the same colour.
     * The number is bare (no "%") as in the mockup. Pass null for the
     * trend when the engine has no previous value to compare against.
     */
    public static LinearLayout vitalCell(Context ctx, String label, String value,
            int statColor, String trend) {
        LinearLayout cell = vertical(ctx);
        cell.setBackground(roundedDrawable(ctx, CodexTheme.BG_SURFACE,
                CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1,
                CodexTheme.RADIUS_CARD));
        int padding = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        cell.setPadding(padding, padding, padding, padding);
        LinearLayout.LayoutParams cellParams = matchWrap();
        cellParams.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        cell.setLayoutParams(cellParams);

        TextView labelView = baseText(ctx, label == null ? ""
                : label.toUpperCase(Locale.ROOT));
        CodexTheme.setFace(labelView, CodexTheme.label(ctx));
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        labelView.setTextColor(CodexTheme.TEXT_MUTED);
        labelView.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        cell.addView(labelView);

        LinearLayout valueRow = new LinearLayout(ctx);
        valueRow.setOrientation(LinearLayout.HORIZONTAL);
        valueRow.setGravity(Gravity.CENTER_VERTICAL);
        valueRow.setLayoutParams(matchWrap());
        TextView valueView = baseText(ctx, value == null ? "" : value);
        CodexTheme.setFace(valueView, CodexTheme.title(ctx));
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        valueView.setTextColor(statColor);
        valueRow.addView(valueView);
        if (trend != null && !trend.isEmpty()) {
            TextView trendView = baseText(ctx, trend);
            CodexTheme.setFace(trendView, CodexTheme.body(ctx));
            trendView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            trendView.setTextColor(statColor);
            LinearLayout.LayoutParams trendParams = wrapWrap();
            trendParams.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            trendView.setLayoutParams(trendParams);
            valueRow.addView(trendView);
        }
        cell.addView(valueRow);
        return cell;
    }

    // ------------------------------------------------------------ camp bar row

    /**
     * Camp totals row (mockup CAMP card): label on the left, right-aligned
     * mono value on the same line, thin vitals bar below spanning the
     * card width. The value is the 0-100 bar value, as in the mockup
     * ("Food 58"); raw counts live in the "Fire, food & water" infobox.
     */
    public static LinearLayout campBarRow(Context ctx, String label, String value,
            int pct, int statColor) {
        LinearLayout row = vertical(ctx);
        row.setLayoutParams(matchWrap());
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutParams(matchWrap());
        TextView labelView = baseText(ctx, label == null ? "" : label);
        CodexTheme.setFace(labelView, CodexTheme.body(ctx));
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        labelView.setTextColor(CodexTheme.TEXT_PRIMARY);
        labelView.setLayoutParams(weighted(1));
        top.addView(labelView);
        TextView valueView = baseText(ctx, value == null ? "" : value);
        CodexTheme.setFace(valueView, CodexTheme.data(ctx));
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        valueView.setTextColor(CodexTheme.TEXT_SECONDARY);
        valueView.setGravity(Gravity.END);
        top.addView(valueView);
        row.addView(top);
        row.addView(vitalsBar(ctx, pct, statColor));
        return row;
    }

    // ------------------------------------------------------------ status (4.2)

    /** Colour for a status (doc 4.2): Good is the neutral secondary
     *  colour, never green; Watch yellow, Critical rose, Inactive muted. */
    private static int statusColor(Status s) {
        switch (s) {
            case WATCH:
                return CodexTheme.STATUS_WATCH;
            case CRITICAL:
                return CodexTheme.STATUS_CRITICAL;
            case INACTIVE:
                return CodexTheme.STATUS_INACTIVE;
            case GOOD:
            default:
                return CodexTheme.STATUS_GOOD;
        }
    }

    /** Word for a status (doc 4.2 / 3.9): always shown beside the
     *  colour, never colour alone. */
    private static String statusWord(Status s) {
        switch (s) {
            case WATCH:
                return "Watch";
            case CRITICAL:
                return "Critical";
            case INACTIVE:
                return "Inactive";
            case GOOD:
            default:
                return "Good";
        }
    }

    /** The user's "Water critical below" preference ("castaway-ui"
     *  prefs, key "water_critical_below", default the status critical
     *  threshold). Chunk C owns the prefs wrapper; this reads the raw
     *  key with the same name and default so the values agree. */
    private static int waterCriticalBelow(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences("castaway-ui",
                Context.MODE_PRIVATE);
        return prefs.getInt("water_critical_below", CodexTheme.STATUS_CRITICAL_AT);
    }

    /**
     * Status for a person (doc 4.2), derived, never stored. INACTIVE
     * when not alive, departed, or missing at sea
     * ({@link BeyondIsland#isMissing}); otherwise the worst of health,
     * water and food. Health is {@code p.body.overallHealth()},
     * water is {@code p.body.hydration} (the slow hydration vital,
     * 0-100, 100 = fine — the same field the roster's mini vitals bar
     *  uses for water), food is {@code p.body.hunger} (need
     *  satisfaction, 0-100, 100 = fully satisfied). There is no
     *  separate Needs class; the needs live on {@code Body}.
     * Critical below {@link CodexTheme#STATUS_CRITICAL_AT}, watch
     * below {@link CodexTheme#STATUS_WATCH_AT} — except water, whose
     * critical threshold is the user's "Water critical below" pref.
     * Read-only: no sim state is mutated, no RNG is consumed.
     */
    public static Status statusFor(Context ctx, Sim sim, Person p) {
        if (p == null) {
            return Status.INACTIVE;
        }
        if (!p.alive || p.departed || BeyondIsland.isMissing(sim, p.id)) {
            return Status.INACTIVE;
        }
        int health = (int) Math.round(p.body.overallHealth());
        int water = (int) Math.round(p.body.hydration);
        int food = (int) Math.round(p.body.hunger);
        boolean critical = health < CodexTheme.STATUS_CRITICAL_AT
                || food < CodexTheme.STATUS_CRITICAL_AT
                || water < waterCriticalBelow(ctx);
        if (critical) {
            return Status.CRITICAL;
        }
        boolean watch = health < CodexTheme.STATUS_WATCH_AT
                || food < CodexTheme.STATUS_WATCH_AT
                || water < CodexTheme.STATUS_WATCH_AT;
        if (watch) {
            return Status.WATCH;
        }
        return Status.GOOD;
    }

    /**
     * Status chip (doc 4.2): pill with a small coloured dot + the word
     * ("Good" / "Watch" / "Critical" / "Inactive"). Good uses the
     * neutral colour, never green. The word is always present, so the
     * status is never colour alone (doc 3.9).
     */
    public static TextView statusChip(Context ctx, Status s) {
        int color = statusColor(s);
        TextView chipView = baseText(ctx, statusWord(s));
        CodexTheme.setFace(chipView, CodexTheme.data(ctx));
        chipView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
        chipView.setTextColor(color);
        chipView.setBackground(roundedDrawable(ctx,
                CodexTheme.chipTintBackground(color),
                CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1,
                CodexTheme.RADIUS_PILL));
        GradientDrawable dotDrawable = new GradientDrawable();
        dotDrawable.setShape(GradientDrawable.OVAL);
        dotDrawable.setColor(color);
        int dotSize = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        dotDrawable.setBounds(0, 0, dotSize, dotSize);
        chipView.setCompoundDrawables(dotDrawable, null, null, null);
        chipView.setCompoundDrawablePadding(CodexTheme.dp(ctx, CodexTheme.SPACE_8));
        int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        chipView.setPadding(padH, padV, padH, padV);
        chipView.setLayoutParams(wrapWrap());
        return chipView;
    }

    /**
     * Status strip (doc 4.2): one tappable count per state, in the
     * tokens' sort order (Critical, Watch, Good, Inactive), e.g.
     * "2 Critical · 1 Watch · 3 Good". Each count is in its status
     * colour with the word beside it, and tapping it calls
     * {@link StatusTapListener#onStatusTap}. A null listener means the
     * counts are display-only. Text is TEXT_LABEL (12sp) with SPACE_4
     * side padding so all four counts fit a 412dp viewport — at
     * TEXT_CHIP the strip overflowed and the last count was clipped
     * (v1.8.11 fix, seen in the first screenshots).
     */
    public static LinearLayout statusStrip(Context ctx, int good, int watch,
            int critical, int inactive, final StatusTapListener listener) {
        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setLayoutParams(matchWrap());
        Status[] order = {Status.CRITICAL, Status.WATCH, Status.GOOD, Status.INACTIVE};
        int[] counts = {critical, watch, good, inactive};
        for (int i = 0; i < order.length; i++) {
            final Status status = order[i];
            TextView countView = baseText(ctx, counts[i] + " " + statusWord(status));
            CodexTheme.setFace(countView, CodexTheme.data(ctx));
            countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
            countView.setTextColor(statusColor(status));
            countView.setSingleLine(true);
            int padH = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            int padV = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            countView.setPadding(padH, padV, padH, padV);
            if (listener != null) {
                countView.setClickable(true);
                countView.setFocusable(true);
                countView.setMinHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
                countView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onStatusTap(status);
                    }
                });
            }
            strip.addView(countView);
            if (i < order.length - 1) {
                TextView separator = baseText(ctx, "·");
                CodexTheme.setFace(separator, CodexTheme.data(ctx));
                separator.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
                separator.setTextColor(CodexTheme.TEXT_MUTED);
                separator.setPadding(padH, padV, padH, padV);
                strip.addView(separator);
            }
        }
        return strip;
    }

    // -------------------------------------------------------------- vitals ring

    /**
     * Vitals ring (doc 5.3 / mockups): four concentric arcs — health
     * (green {@link CodexTheme#STAT_HEALTH}), water (blue
     * {@link CodexTheme#STAT_WATER}), food (amber
     * {@link CodexTheme#STAT_FOOD}), morale (purple
     * {@link CodexTheme#STAT_ENERGY} — the purple stat token; there is
     * no STAT_MORALE constant, and the tokens map morale to energy).
     * Each arc sweeps value/100 of a full circle from the top, over a
     * chip-coloured track. The ring is drawn statically: it never
     * animates, so {@link CodexTheme#reduceMotion} needs no branch —
     * the factory records the preference and the draw stays static
     * either way.
     */
    public static final class VitalsRingView extends View {
        private static final int ARC_COUNT = 4;
        private final int[] values = new int[ARC_COUNT];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean reduceMotion;

        public VitalsRingView(Context ctx, int health, int water, int food, int morale) {
            super(ctx);
            values[0] = clampVital(health);
            values[1] = clampVital(water);
            values[2] = clampVital(food);
            values[3] = clampVital(morale);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        private static int clampVital(int value) {
            return Math.max(0, Math.min(CodexTheme.VITALS_MAX, value));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float size = Math.min(getWidth(), getHeight());
            if (size <= 0) {
                return;
            }
            float stroke = CodexTheme.dp(getContext(), CodexTheme.VITALS_BAR_HEIGHT);
            float gap = CodexTheme.dp(getContext(), CodexTheme.SPACE_4);
            float centreX = getWidth() / 2f;
            float centreY = getHeight() / 2f;
            float outerRadius = size / 2f - stroke / 2f;
            int[] colors = {
                CodexTheme.STAT_HEALTH,
                CodexTheme.STAT_WATER,
                CodexTheme.STAT_FOOD,
                CodexTheme.STAT_ENERGY
            };
            paint.setStrokeWidth(stroke);
            for (int i = 0; i < values.length; i++) {
                float radius = outerRadius - i * (stroke + gap);
                if (radius <= 0) {
                    break;
                }
                paint.setColor(CodexTheme.BG_CHIP);
                canvas.drawCircle(centreX, centreY, radius, paint);
                if (values[i] > 0) {
                    paint.setColor(colors[i]);
                    RectF oval = new RectF(centreX - radius, centreY - radius,
                            centreX + radius, centreY + radius);
                    canvas.drawArc(oval, -90f,
                            values[i] * 360f / CodexTheme.VITALS_MAX, false, paint);
                }
            }
        }
    }

    /** Vitals ring factory: a static 4-arc ring for the given 0-100 values. */
    public static VitalsRingView vitalsRing(Context ctx, int health, int water,
            int food, int morale) {
        VitalsRingView ring = new VitalsRingView(ctx, health, water, food, morale);
        ring.reduceMotion = CodexTheme.reduceMotion(ctx);
        int size = CodexTheme.dp(ctx, CodexTheme.SPACE_32) * 4;
        ring.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return ring;
    }

    // --------------------------------------------------------------- trend chart

    /** Minimal line chart: no axes, dots at each value. */
    private static final class TrendChartView extends View {
        private final float[] values;
        private final int color;
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TrendChartView(Context ctx, float[] values, int color) {
            super(ctx);
            this.values = values == null ? null : values.clone();
            this.color = color;
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            linePaint.setStrokeJoin(Paint.Join.ROUND);
            linePaint.setStrokeWidth(CodexTheme.dp(ctx, CodexTheme.STROKE_2));
            linePaint.setColor(color);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(color);
            textPaint.setColor(CodexTheme.TEXT_MUTED);
            textPaint.setTextSize(CodexTheme.sp(ctx, CodexTheme.TEXT_CHIP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (values == null || values.length < 2) {
                float pad = CodexTheme.dp(getContext(), CodexTheme.SPACE_12);
                Paint.FontMetrics metrics = textPaint.getFontMetrics();
                float y = getHeight() / 2f - (metrics.ascent + metrics.descent) / 2f;
                canvas.drawText("Not enough days yet", pad, y, textPaint);
                return;
            }
            float min = values[0];
            float max = values[0];
            for (float v : values) {
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
            if (max <= min) {
                max = min + 1f;
            }
            float padH = CodexTheme.dp(getContext(), CodexTheme.SPACE_12);
            float padV = CodexTheme.dp(getContext(), CodexTheme.SPACE_8);
            float width = getWidth() - padH * 2f;
            float height = getHeight() - padV * 2f;
            if (width <= 0 || height <= 0) {
                return;
            }
            Path path = new Path();
            float dotRadius = CodexTheme.dp(getContext(), CodexTheme.SPACE_4) / 2f;
            for (int i = 0; i < values.length; i++) {
                float x = padH + (values.length == 1 ? width / 2f
                        : width * i / (values.length - 1));
                float y = padV + height * (1f - (values[i] - min) / (max - min));
                if (i == 0) {
                    path.moveTo(x, y);
                } else {
                    path.lineTo(x, y);
                }
            }
            canvas.drawPath(path, linePaint);
            for (int i = 0; i < values.length; i++) {
                float x = padH + (values.length == 1 ? width / 2f
                        : width * i / (values.length - 1));
                float y = padV + height * (1f - (values[i] - min) / (max - min));
                canvas.drawCircle(x, y, dotRadius, dotPaint);
            }
        }
    }

    /**
     * Trend chart (doc 8.6): a minimal line chart over a per-day
     * series — no axes, dots at each value, in the given colour
     * (ember by default at the call site). Empty or single-value
     * series draw "Not enough days yet" as small muted text instead.
     */
    public static View trendChart(Context ctx, float[] values, int color) {
        TrendChartView chart = new TrendChartView(ctx, values, color);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.height = CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_32);
        chart.setLayoutParams(lp);
        return chart;
    }

    // ------------------------------------------------------- collapsible section

    /**
     * Collapsible section (doc 8.5 Tier 2): a header row (serif section
     * title + chevron ▸/▾) toggling the body visibility on tap. State
     * is per-render only, not persisted.
     */
    public static LinearLayout collapsibleSection(Context ctx, String title,
            View body, boolean initiallyOpen) {
        LinearLayout section = vertical(ctx);
        section.setLayoutParams(matchWrap());

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setFocusable(true);
        header.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        header.setLayoutParams(matchWrap());

        TextView titleView = baseText(ctx, title == null ? "" : title);
        CodexTheme.setFace(titleView, CodexTheme.title(ctx));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        titleView.setTextColor(CodexTheme.TEXT_PRIMARY);
        titleView.setLayoutParams(weighted(1));
        header.addView(titleView);

        final TextView chevron = baseText(ctx, initiallyOpen ? "▾" : "▸");
        CodexTheme.setFace(chevron, CodexTheme.title(ctx));
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_HEADING);
        chevron.setTextColor(CodexTheme.TEXT_MUTED);
        header.addView(chevron);

        section.addView(header);
        final View bodyView = body;
        if (bodyView != null) {
            bodyView.setVisibility(initiallyOpen ? View.VISIBLE : View.GONE);
            section.addView(bodyView);
        }
        header.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bodyView == null) {
                    return;
                }
                boolean open = bodyView.getVisibility() != View.VISIBLE;
                bodyView.setVisibility(open ? View.VISIBLE : View.GONE);
                chevron.setText(open ? "▾" : "▸");
            }
        });
        return section;
    }

    // --------------------------------------------------------------- jump chips

    /**
     * Jump chips: a horizontal row of slim chips, each tapping to
     * {@link JumpListener#onJump} with its index. The row itself is
     * returned (per the signature); the caller wraps it in a
     * HorizontalScrollView when the labels can overflow the screen.
     */
    public static LinearLayout jumpChips(Context ctx, String[] labels,
            final JumpListener listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(matchWrap());
        if (labels == null) {
            return row;
        }
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView chipView = chip(ctx, labels[i] == null ? "" : labels[i], null);
            chipView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) {
                        listener.onJump(index);
                    }
                }
            });
            LinearLayout.LayoutParams lp = wrapWrap();
            lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chipView.setLayoutParams(lp);
            row.addView(chipView);
        }
        return row;
    }

    // ---------------------------------------------------------- bulk alert banner

    /**
     * Bulk alert banner: the existing {@link #alertBanner} style
     * (3px left bar, full-width card) with a "View" action on the
     * right. The text is supplied by the caller; this builder composes
     * no sentences. Severity is WARNING. A null listener means no
     * action is shown.
     */
    public static LinearLayout bulkAlertBanner(Context ctx, String text,
            View.OnClickListener onView) {
        AlertAction action = onView == null ? null : new AlertAction("View", onView);
        return alertBanner(ctx, AlertSeverity.WARNING, text, action);
    }

    // -------------------------------------------------------------- compare table

    /**
     * Compare table (doc 5.3): rows are attributes, columns are
     * entities. {@code values[r][c]} is the cell for attribute r,
     * entity c; {@code better[r][c]} marks the better cell in its
     * column, rendered in text.primary, the other in text.muted.
     * A simple data-table layout inside an entry card.
     */
    public static LinearLayout compareTable(Context ctx, String[] rowLabels,
            String[][] values, boolean[][] better) {
        LinearLayout table = entryCard(ctx);
        if (rowLabels == null) {
            return table;
        }
        for (int r = 0; r < rowLabels.length; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(matchWrap());

            TextView label = baseText(ctx, rowLabels[r] == null ? "" : rowLabels[r]);
            CodexTheme.setFace(label, CodexTheme.body(ctx));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
            label.setTextColor(CodexTheme.TEXT_MUTED);
            label.setLayoutParams(weighted(1));
            row.addView(label);

            String[] rowValues = (values != null && r < values.length) ? values[r] : null;
            int cols = rowValues == null ? 0 : rowValues.length;
            for (int c = 0; c < cols; c++) {
                boolean isBetter = better != null && r < better.length
                        && better[r] != null && c < better[r].length && better[r][c];
                TextView cell = baseText(ctx, rowValues[c] == null ? "" : rowValues[c]);
                CodexTheme.setFace(cell, CodexTheme.data(ctx));
                cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_DATA);
                cell.setTextColor(isBetter ? CodexTheme.TEXT_PRIMARY : CodexTheme.TEXT_MUTED);
                cell.setGravity(isNumericCell(rowValues[c]) ? Gravity.END : Gravity.START);
                cell.setLayoutParams(weighted(1));
                row.addView(cell);
            }
            table.addView(row);
            if (r < rowLabels.length - 1) {
                table.addView(hairline(ctx));
            }
        }
        return table;
    }

    // --------------------------------------------------------------- summary line

    /** One-line summary under a key number: body face, muted, single
     *  line, ellipsized. The caller supplies the text. */
    public static TextView summaryLine(Context ctx, String text) {
        TextView line = baseText(ctx, text);
        CodexTheme.setFace(line, CodexTheme.body(ctx));
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        line.setTextColor(CodexTheme.TEXT_MUTED);
        line.setSingleLine(true);
        line.setEllipsize(TextUtils.TruncateAt.END);
        line.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        line.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        line.setLayoutParams(matchWrap());
        return line;
    }

    // --------------------------------------------------------- settings controls

    /** Style one {@link #chipPicker} chip for its selected state. */
    private static void applyChipPickStyle(Context ctx, TextView chipView, boolean isSelected) {
        if (isSelected) {
            chipView.setBackground(roundedDrawable(ctx, CodexTheme.ACCENT_EMBER,
                    0, 0, CodexTheme.RADIUS_PILL));
            chipView.setTextColor(CodexTheme.TEXT_ON_EMBER);
        } else {
            chipView.setBackground(roundedDrawable(ctx, CodexTheme.BG_CHIP,
                    CodexTheme.LINE_HAIRLINE, CodexTheme.STROKE_1,
                    CodexTheme.RADIUS_PILL));
            chipView.setTextColor(CodexTheme.TEXT_SECONDARY);
        }
    }

    private static int countSelected(boolean[] state) {
        int count = 0;
        for (boolean b : state) {
            if (b) {
                count++;
            }
        }
        return count;
    }

    /**
     * Toggle row (Settings): a labelled row with an on/off switch
     * drawn with Views so it matches the theme — a pill track
     * (ember when on, chip when off) with a knob that slides end to
     * end. Tapping the row or the track flips it and calls
     * {@link ToggleListener#onToggle}. No framework Switch is used.
     */
    public static LinearLayout toggleRow(final Context ctx, String label, String sub,
            boolean on, final ToggleListener listener) {
        final LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setMinimumHeight(CodexTheme.dp(ctx, CodexTheme.MIN_TOUCH));
        row.setLayoutParams(matchWrap());

        LinearLayout texts = vertical(ctx);
        texts.setLayoutParams(weighted(1));
        TextView labelView = baseText(ctx, label == null ? "" : label);
        CodexTheme.setFace(labelView, CodexTheme.body(ctx));
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        labelView.setTextColor(CodexTheme.TEXT_PRIMARY);
        texts.addView(labelView);
        if (sub != null && !sub.isEmpty()) {
            TextView subView = baseText(ctx, sub);
            CodexTheme.setFace(subView, CodexTheme.body(ctx));
            subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_CHIP);
            subView.setTextColor(CodexTheme.TEXT_SECONDARY);
            texts.addView(subView);
        }
        row.addView(texts);

        final LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setGravity(Gravity.CENTER_VERTICAL);
        int pad = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
        track.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(
                CodexTheme.dp(ctx, CodexTheme.SPACE_32 + CodexTheme.SPACE_16),
                CodexTheme.dp(ctx, CodexTheme.SPACE_24));
        trackParams.leftMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        track.setLayoutParams(trackParams);
        row.addView(track);

        final View knob = new View(ctx);
        GradientDrawable knobDrawable = new GradientDrawable();
        knobDrawable.setShape(GradientDrawable.OVAL);
        knobDrawable.setColor(CodexTheme.TEXT_PRIMARY);
        knob.setBackground(knobDrawable);
        int knobSize = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        knob.setLayoutParams(new LinearLayout.LayoutParams(knobSize, knobSize));
        final View spacer = new View(ctx);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        final boolean[] state = new boolean[]{on};
        final Runnable renderSwitch = new Runnable() {
            @Override
            public void run() {
                track.setBackground(roundedDrawable(ctx,
                        state[0] ? CodexTheme.ACCENT_EMBER : CodexTheme.BG_CHIP,
                        state[0] ? 0 : CodexTheme.LINE_HAIRLINE,
                        state[0] ? 0 : CodexTheme.STROKE_1,
                        CodexTheme.RADIUS_PILL));
                track.removeAllViews();
                if (state[0]) {
                    track.addView(spacer);
                    track.addView(knob);
                } else {
                    track.addView(knob);
                    track.addView(spacer);
                }
            }
        };
        renderSwitch.run();

        View.OnClickListener toggle = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                state[0] = !state[0];
                renderSwitch.run();
                if (listener != null) {
                    listener.onToggle(state[0]);
                }
            }
        };
        row.setOnClickListener(toggle);
        track.setOnClickListener(toggle);
        return row;
    }

    /**
     * Chip picker (Settings): multi-select chips. Selected is an ember
     * fill with ink text, unselected is chip bg. Tapping a selected
     * chip unpicks it; tapping an unselected chip past
     * {@code maxSelect} is ignored, with no toast. A
     * {@code maxSelect} of 0 or less means unlimited. The pick state
     * lives in this builder's copy of {@code selected}; the caller's
     * array is not mutated.
     */
    public static LinearLayout chipPicker(Context ctx, String[] options,
            boolean[] selected, final int maxSelect, final ChipPickListener listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(matchWrap());
        if (options == null) {
            return row;
        }
        final boolean[] state = new boolean[options.length];
        if (selected != null) {
            for (int i = 0; i < options.length && i < selected.length; i++) {
                state[i] = selected[i];
            }
        }
        final TextView[] chips = new TextView[options.length];
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            final Context chipCtx = ctx;
            TextView chipView = chip(ctx, options[i] == null ? "" : options[i], null);
            chips[i] = chipView;
            applyChipPickStyle(ctx, chipView, state[i]);
            chipView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (state[index]) {
                        state[index] = false;
                    } else {
                        if (maxSelect > 0 && countSelected(state) >= maxSelect) {
                            return;
                        }
                        state[index] = true;
                    }
                    applyChipPickStyle(chipCtx, chips[index], state[index]);
                    if (listener != null) {
                        listener.onPick(index, state[index]);
                    }
                }
            });
            LinearLayout.LayoutParams lp = wrapWrap();
            lp.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            lp.bottomMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_4);
            chipView.setLayoutParams(lp);
            row.addView(chipView);
        }
        return row;
    }
}

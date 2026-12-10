package com.castaway.sim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;

/**
 * Castaway Codex design tokens (CODEX-DESIGN.md section 3).
 *
 * <p>Single source of truth for every colour, spacing, radius, type size
 * and font used by the Codex redesign. Components in {@link CodexWidgets}
 * reference these constants only — no raw hex, font name or spacing value
 * lives in a component (sign-off checklist 8.8).
 *
 * <p>All colours are dark-only (the app is always in "note mode").
 * Fonts are loaded from {@code assets/fonts/} with a defensive fallback
 * chain, so this class works even if the Fraunces / Inter / JetBrains Mono
 * bundles have not landed yet: bundled face -&gt; existing Noto face -&gt;
 * platform default face. A missing asset never throws.
 *
 * <p>Plain Java + framework only, zero dependencies, minSdk 26.
 */
public final class CodexTheme {

    private CodexTheme() {}

    // ---------------------------------------------------------------- colours
    // 3.1 backgrounds

    /** App background (ink). */
    public static final int BG_PAGE = 0xFF0F1110;
    /** Cards, sheets. */
    public static final int BG_SURFACE = 0xFF181B19;
    /** Raised cards, modals. */
    public static final int BG_RAISED = 0xFF22262A;
    /** Chips, input fields. */
    public static final int BG_CHIP = 0xFF2A2F2B;
    /** Dividers, card borders (1px). */
    public static final int LINE_HAIRLINE = 0xFF2E332F;

    // 3.1 text

    /** Body text (warm paper white). */
    public static final int TEXT_PRIMARY = 0xFFECE7DA;
    /** Supporting text. */
    public static final int TEXT_SECONDARY = 0xFFA9A596;
    /** Captions, timestamps. */
    public static final int TEXT_MUTED = 0xFF8C897E;

    // 3.1 accent

    /** Brand accent: primary buttons, active tab, links, the fire icon. */
    public static final int ACCENT_EMBER = 0xFFE8823A;
    /** Ember at 15% for selected backgrounds. */
    public static final int ACCENT_EMBER_SOFT = 0x26E8823A;

    // 3.1 stat colours (data only, never decoration)

    /** Health, success, "alive". */
    public static final int STAT_HEALTH = 0xFF6FBF73;
    /** Hydration, rain, sea. */
    public static final int STAT_WATER = 0xFF5BA8D6;
    /** Hunger, food stock. */
    public static final int STAT_FOOD = 0xFFE3B04B;
    /** Energy, rest, morale. */
    public static final int STAT_ENERGY = 0xFFB48CE0;
    /** Injury, threat, death, critical alerts. */
    public static final int STAT_DANGER = 0xFFF0607A;

    // 3.1 status colours (tokens: status.good / watch / critical / inactive)

    /** Status good (above the watch threshold). */
    public static final int STATUS_GOOD = 0xFFA9A596;
    /** Status watch (between the critical and watch thresholds). */
    public static final int STATUS_WATCH = 0xFFF2C94C;
    /** Status critical (below the critical threshold). */
    public static final int STATUS_CRITICAL = 0xFFF0607A;
    /** Status inactive (no live value). */
    public static final int STATUS_INACTIVE = 0xFF8C897E;

    // 9.3 reserve palette — categories only (factions, teams, biomes),
    // in this order. Never for single stats, always paired with a label.
    public static final int RESERVE_TEAL = 0xFF4FB3A6;
    public static final int RESERVE_ROSE = 0xFFD9789A;
    public static final int RESERVE_SAND = 0xFFC9B48A;
    public static final int RESERVE_SLATE = 0xFF8FA3BF;
    public static final int RESERVE_MOSS = 0xFF9DBF6F;

    /** Reserve palette in doc order (9.3). */
    public static final int[] RESERVE_PALETTE = {
        RESERVE_TEAL, RESERVE_ROSE, RESERVE_SAND, RESERVE_SLATE, RESERVE_MOSS
    };

    /** Ink text on an ember fill (same ink as the page background). */
    public static final int TEXT_ON_EMBER = BG_PAGE;

    // ------------------------------------------------------- tints and alphas

    /** Alpha for a 15% tint background (stat chip, doc 3.1). */
    public static final int TINT_ALPHA_15 = 38;
    /** Alpha for a 10% fill (trend chart, doc 8.6). */
    public static final int TINT_ALPHA_10 = 26;

    // ---------------------------------------------------------------- spacing
    // 3.3 — 4px base grid. All values are dp.

    public static final int SPACE_4 = 4;
    public static final int SPACE_8 = 8;
    public static final int SPACE_12 = 12;
    public static final int SPACE_16 = 16;
    public static final int SPACE_24 = 24;
    public static final int SPACE_32 = 32;

    /** Screen padding. */
    public static final int SCREEN_PADDING = SPACE_16;
    /** Gap between cards. */
    public static final int CARD_GAP = SPACE_12;
    /** Padding inside cards. */
    public static final int CARD_PADDING = SPACE_16;

    /** Bottom tab bar height (plus safe area, handled by the host). */
    public static final int TAB_BAR_HEIGHT = 64;

    // ------------------------------------------------------------- radii (dp)

    /** Cards and sheets. */
    public static final int RADIUS_CARD = 14;
    /** Sheet top corners. */
    public static final int RADIUS_SHEET_TOP = 20;
    /** Portraits (round-cornered squares). */
    public static final int RADIUS_PORTRAIT = 12;
    /** Tooltips. */
    public static final int RADIUS_TOOLTIP = 8;
    /** Pill (buttons and chips): fully round. Large enough that any
     *  button/chip height resolves to a semicircle at each end. */
    public static final int RADIUS_PILL = 999;

    // ------------------------------------------------------------ strokes (dp)

    /** Hairline border. */
    public static final int STROKE_1 = 1;
    /** Portrait danger / pulse ring. */
    public static final int STROKE_2 = 2;
    /** Alert banner left bar. */
    public static final int STROKE_3 = 3;

    // ------------------------------------------------------------- sizes (dp)

    /** Vitals bar height. */
    public static final int VITALS_BAR_HEIGHT = 4;
    /** Map card height (mockup: compact card, ~200dp — NOT the doc 5.1
     *  ~55%-of-screen map; the mockups are the spec). */
    public static final int MAP_HEIGHT = 200;
    /** Map sea (mockup 2729_4_5ymy.jpg: dark slate teal — eyeballed;
     *  Pedro's phone is the final judge). */
    public static final int MAP_SEA = 0xFF1B2A33;
    /** Map island blob (mockup: muted dark sage green). */
    public static final int MAP_ISLAND = 0xFF46543F;
    /** Minimum height of an interactive chip (mockup chips are slim,
     *  ~26-32dp; deviates from doc 10's 44dp touch target per the
     *  mockups — the 44dp value made every chip a tall pill). */
    public static final int CHIP_MIN_HEIGHT = 32;
    /** Outline icon size (doc 9.4: 20px). */
    public static final int ICON_SIZE = 20;
    /** Outline icon stroke width in dp (doc 9.4: 1.5px stroke). */
    public static final float ICON_STROKE_DP = 1.5f;
    /** Roster tile height (mockup: landscape avatar tile). */
    public static final int ROSTER_TILE_HEIGHT = 64;
    /** Alpha for a dimmed (deceased) roster card (mockup: dimmed card). */
    public static final float DIMMED_ALPHA = 0.6f;
    /** Grab handle width / height (sheet). */
    public static final int GRAB_HANDLE_WIDTH = 36;
    public static final int GRAB_HANDLE_HEIGHT = 4;
    /** Primary / secondary button height. */
    public static final int BUTTON_HEIGHT = 48;
    /** Minimum touch target (doc 10). */
    public static final int MIN_TOUCH = 44;
    /** Alert banner left-bar width. */
    public static final int ALERT_BAR_WIDTH = 3;

    // ----------------------------------------------------------- type sizes
    // 3.2 — sizes are sp.

    /** Display number (key number). */
    public static final int TEXT_DISPLAY = 40;
    /** Title (entry names). */
    public static final int TEXT_TITLE = 24;
    /** Heading (section headers). */
    public static final int TEXT_HEADING = 17;
    /** Body. */
    public static final int TEXT_BODY = 16;
    /** Journal (log entries). */
    public static final int TEXT_JOURNAL = 16;
    /** Data / chip. */
    public static final int TEXT_DATA = 13;
    /** Chip value (same as the data size, 13). */
    public static final int TEXT_CHIP = 13;
    /** Tooltip body. */
    public static final int TEXT_TOOLTIP = 13;
    /** Label (section labels). */
    public static final int TEXT_LABEL = 12;

    /** Body line-height multiplier (1.6). */
    public static final float LINE_HEIGHT_BODY = 1.6f;
    /** Label letter tracking (+6%). */
    public static final float LETTER_SPACING_LABEL = 0.06f;
    /** Display-number letter tracking (mockup "DAY 14" is widely tracked). */
    public static final float LETTER_SPACING_DISPLAY = 0.06f;

    // ------------------------------------------------------------- thresholds

    /** Vitals scale maximum (0-100). */
    public static final int VITALS_MAX = 100;
    /** Vitals bar turns stat.danger below this value. */
    public static final int DANGER_THRESHOLD = 25;
    /** Status is critical below this value (tokens: status.thresholds.critical).
     *  Same value and concept as {@link #DANGER_THRESHOLD}, which is left
     *  untouched — other code may reference it. */
    public static final int STATUS_CRITICAL_AT = 25;
    /** Status is watch from the critical threshold up to this value, and
     *  good above it (tokens: status.thresholds.watch). */
    public static final int STATUS_WATCH_AT = 60;

    // ------------------------------------------------------------------- dp/sp

    /** Same dp() helper as WikiUi (duplicated here so this class does not
     *  depend on WikiUi). */
    public static int dp(Context ctx, int dp) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return (int) (dp * d + 0.5f);
    }

    /** Same sp() helper as WikiUi (duplicated here so this class does not
     *  depend on WikiUi). */
    public static int sp(Context ctx, int sp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                ctx.getResources().getDisplayMetrics());
    }

    // ------------------------------------------------------------------ fonts

    // Asset filenames under assets/fonts/. The fonts worker bundles these
    // in parallel; every loader falls back to the existing Noto files and
    // then to a platform default if an asset is missing.
    private static final String FONT_FRAUNCES_SEMIBOLD = "fonts/Fraunces-SemiBold.ttf";
    private static final String FONT_FRAUNCES_REGULAR = "fonts/Fraunces-Regular.ttf";
    private static final String FONT_FRAUNCES_ITALIC = "fonts/Fraunces-Italic.ttf";
    private static final String FONT_INTER_SEMIBOLD = "fonts/Inter-SemiBold.ttf";
    private static final String FONT_INTER_REGULAR = "fonts/Inter-Regular.ttf";
    private static final String FONT_MONO_SEMIBOLD = "fonts/JetBrainsMono-SemiBold.ttf";
    private static final String FONT_MONO_MEDIUM = "fonts/JetBrainsMono-Medium.ttf";
    private static final String FONT_MONO_REGULAR = "fonts/JetBrainsMono-Regular.ttf";
    private static final String FONT_NOTO_SERIF = "fonts/NotoSerif-Regular.ttf";
    private static final String FONT_NOTO_SANS = "fonts/NotoSans-Regular.ttf";

    private static Typeface displayFace;
    private static Typeface titleFace;
    private static Typeface headingFace;
    private static Typeface bodyFace;
    private static Typeface journalFace;
    private static Typeface dataFace;
    private static Typeface labelFace;

    private static Typeface loadFont(Context ctx, String asset, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), asset);
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Display number: Fraunces SemiBold 40. The mockups render every
     *  key number in the serif face ("DAY 14", health "72%", stock "6")
     *  — Pedro's mockups (2026-11-28) override doc 3.2's mono assignment
     *  here. Mono stays for data / chips / timestamps (see {@link #data}).
     *  Fallback: Fraunces regular, then platform serif. */
    public static Typeface display(Context ctx) {
        if (displayFace == null) {
            Typeface fallback = loadFont(ctx, FONT_FRAUNCES_REGULAR, Typeface.SERIF);
            displayFace = loadFont(ctx, FONT_FRAUNCES_SEMIBOLD, fallback);
        }
        return displayFace;
    }

    /** Title: Fraunces 24/600. Fallback: Noto serif, then platform serif. */
    public static Typeface title(Context ctx) {
        if (titleFace == null) {
            Typeface fallback = loadFont(ctx, FONT_NOTO_SERIF, Typeface.SERIF);
            titleFace = loadFont(ctx, FONT_FRAUNCES_SEMIBOLD, fallback);
        }
        return titleFace;
    }

    /** Heading: Inter 17/600. Fallback: Noto sans, then platform bold. */
    public static Typeface heading(Context ctx) {
        if (headingFace == null) {
            Typeface fallback = loadFont(ctx, FONT_NOTO_SANS, Typeface.DEFAULT_BOLD);
            headingFace = loadFont(ctx, FONT_INTER_SEMIBOLD, fallback);
        }
        return headingFace;
    }

    /** Body: Inter 16/400. Fallback: Noto sans, then platform default. */
    public static Typeface body(Context ctx) {
        if (bodyFace == null) {
            Typeface fallback = loadFont(ctx, FONT_NOTO_SANS, Typeface.DEFAULT);
            bodyFace = loadFont(ctx, FONT_INTER_REGULAR, fallback);
        }
        return bodyFace;
    }

    /** Journal: Fraunces upright 16/400 (tokens: journal is upright, not
     *  italic — italic only for short quotes). Fallback: Noto serif
     *  upright, then platform serif. */
    public static Typeface journal(Context ctx) {
        if (journalFace == null) {
            Typeface fallback = loadFont(ctx, FONT_NOTO_SERIF, Typeface.SERIF);
            journalFace = loadFont(ctx, FONT_FRAUNCES_REGULAR, fallback);
        }
        return journalFace;
    }

    /** Data / chip: JetBrains Mono 13/500. Fallback: mono regular, then platform monospace. */
    public static Typeface data(Context ctx) {
        if (dataFace == null) {
            Typeface fallback = loadFont(ctx, FONT_MONO_REGULAR, Typeface.MONOSPACE);
            dataFace = loadFont(ctx, FONT_MONO_MEDIUM, fallback);
        }
        return dataFace;
    }

    /** Label: Inter 12/600 caps. Fallback: Noto sans, then platform bold. */
    public static Typeface label(Context ctx) {
        if (labelFace == null) {
            Typeface fallback = loadFont(ctx, FONT_NOTO_SANS, Typeface.DEFAULT_BOLD);
            labelFace = loadFont(ctx, FONT_INTER_SEMIBOLD, fallback);
        }
        return labelFace;
    }

    /** Apply a bundled face at its intrinsic weight. Mirrors WikiUi.setFace:
     *  the one-arg setTypeface keeps the exact cached instance, and fake
     *  bold is cleared so the face does not get a second bold bite. */
    public static void setFace(android.widget.TextView tv, Typeface face) {
        tv.setTypeface(face);
        tv.getPaint().setFakeBoldText(false);
    }

    // ----------------------------------------------------------- stat colours

    /** Reduce-motion preference ("castaway-ui" prefs, key "reduce_motion",
     *  default false). Read by the shell/widgets chunks before animating;
     *  this class implements no animation itself. */
    public static boolean reduceMotion(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences("castaway-ui",
                Context.MODE_PRIVATE);
        return prefs.getBoolean("reduce_motion", false);
    }

    /**
     * Background for a stat-coloured chip: the stat colour at 15% tint.
     * Text on it uses the stat colour at full strength (see
     * {@link #chipTintText(int)}), per doc 3.1.
     */
    public static int chipTintBackground(int statColor) {
        return Color.argb(TINT_ALPHA_15,
                Color.red(statColor), Color.green(statColor), Color.blue(statColor));
    }

    /** Text colour for a stat-coloured chip: the stat colour at full strength. */
    public static int chipTintText(int statColor) {
        return statColor;
    }

    /**
     * Map a new stat to the closest existing meaning (doc 9.3):
     * life / condition -&gt; health; liquids / weather / sea -&gt; water;
     * food / supplies / resources -&gt; food; rest / mood / social -&gt;
     * energy; harm / threat / sickness -&gt; danger. Anything else uses
     * text.primary. No new colours are invented for single stats.
     *
     * <p>The match is a case-insensitive substring test on the supplied
     * meaning word or phrase (e.g. "hydration", "food stock", "morale").
     * A null or empty meaning maps to text.primary.
     */
    public static int statColorFor(String meaning) {
        if (meaning == null) {
            return TEXT_PRIMARY;
        }
        String m = meaning.trim().toLowerCase(java.util.Locale.ROOT);
        if (m.isEmpty()) {
            return TEXT_PRIMARY;
        }
        if (containsAny(m, "life", "condition", "health", "alive", "survival", "vital")) {
            return STAT_HEALTH;
        }
        if (containsAny(m, "liquid", "water", "hydration", "rain", "sea", "weather", "thirst")) {
            return STAT_WATER;
        }
        if (containsAny(m, "food", "hunger", "suppl", "resource", "stock", "eat", "meal")) {
            return STAT_FOOD;
        }
        if (containsAny(m, "rest", "mood", "social", "energy", "morale", "sleep", "tired")) {
            return STAT_ENERGY;
        }
        if (containsAny(m, "harm", "threat", "sick", "injury", "danger", "death", "disease",
                "wound", "pain", "fear", "stress")) {
            return STAT_DANGER;
        }
        return TEXT_PRIMARY;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}

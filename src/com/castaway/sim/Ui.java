package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * v2.0 look: clean, dark, built around pictures. One small kit of
 * colours, type and building blocks that every new screen uses, so the
 * screens stay consistent. Framework Views only.
 */
public final class Ui {
    private Ui() {}

    // v2.0 look: a blue-black ground, one typeface, even figures, hairline rows.
    // Green is good, amber is watch, red is bad, blue is the thing to press;
    // coral is kept for the camp and its fire.
    public static final int BG = 0xFF0A0D12, CARD = 0xFF0F141B, RAISED = 0xFF171D26,
            LINE = 0xFF1E2631, TEXT = 0xFFF2F5F8, SUB = 0xFF8B97A7,
            CORAL = 0xFFFF9A78, CORAL_BG = 0xFF2A1A14, GREEN = 0xFF2FBF8F, GREEN_BG = 0xFF0F3329,
            AMBER = 0xFFE2B04A, AMBER_BG = 0xFF33290F, RED = 0xFFFF8090, RED_BG = 0xFF3A1820,
            VIOLET = 0xFFA78BFA, VIOLET_TEXT = 0xFFC4B5FD, VIOLET_BG = 0xFF2A2440,
            BLUE = 0xFF6EA8FF, BLUE_BG = 0xFF16233B, GO = 0xFF2563EB;

    /** Side margin of every screen. */
    public static final int EDGE = 14;

    /** Largest corner on anything: the look is square-shouldered. */
    public static final float CORNER = 8f;

    public static final int W_REGULAR = 0, W_SEMI = 1, W_BOLD = 2;

    private static Typeface regular, semi;

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    private static Typeface face(Context c, boolean semiBold) {
        if (regular == null) {
            try { regular = Typeface.createFromAsset(c.getAssets(), "fonts/Barlow-Regular.ttf"); }
            catch (Exception e) { regular = Typeface.SANS_SERIF; }
            try { semi = Typeface.createFromAsset(c.getAssets(), "fonts/Barlow-SemiBold.ttf"); }
            catch (Exception e) { semi = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); }
        }
        return semiBold ? semi : regular;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(face(c, weight != W_REGULAR));
        t.setFontFeatureSettings("tnum");
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    public static TextView lines(TextView t, int max) {
        t.setMaxLines(max);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    public static GradientDrawable round(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, Math.min(radiusDp, CORNER)));
        return g;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** A rounded card. Children are clipped to the corners. */
    public static LinearLayout card(Context c, float radiusDp, int padDp) {
        LinearLayout l = col(c);
        GradientDrawable bg = round(CARD, radiusDp, c);
        bg.setStroke(Math.max(1, dp(c, 1)), LINE);
        l.setBackground(bg);
        l.setClipToOutline(true);
        int p = dp(c, padDp);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** Adds {@code child} to a screen column with the side margin and a gap above. */
    public static void add(LinearLayout parent, View child, int topDp, boolean edge) {
        Context c = parent.getContext();
        LinearLayout.LayoutParams p = fill();
        p.topMargin = dp(c, topDp);
        if (edge) { p.leftMargin = dp(c, EDGE); p.rightMargin = dp(c, EDGE); }
        parent.addView(child, p);
    }

    public static View space(Context c, int wDp, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, wDp), dp(c, hDp)));
        return v;
    }

    public static TextView chip(Context c, String s, int fg, int bg) {
        TextView t = text(c, s, 13, fg, W_SEMI);
        t.setBackground(round(bg, 4, c));
        t.setPadding(dp(c, 8), dp(c, 2), dp(c, 8), dp(c, 3));
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Page title row: big title on the left, an optional quiet note on the right. */
    public static LinearLayout title(Context c, String title, String note) {
        LinearLayout r = row(c);
        TextView t = text(c, title, 26, TEXT, W_BOLD);
        r.addView(t, weight());
        if (note != null) r.addView(lines(text(c, note, 14, SUB, W_REGULAR), 1));
        return r;
    }

    /** Section heading with an optional coral link on the right. */
    public static LinearLayout heading(Context c, String title, String link, View.OnClickListener go) {
        LinearLayout r = row(c);
        r.addView(text(c, title, 18, TEXT, W_BOLD), weight());
        if (link != null) {
            TextView l = text(c, link, 15, BLUE, W_SEMI);
            l.setPadding(dp(c, 12), dp(c, 8), 0, dp(c, 8));
            l.setOnClickListener(go);
            r.addView(l);
        }
        return r;
    }

    public static TextView button(Context c, String label, View.OnClickListener go) {
        TextView b = text(c, label, 15, TEXT, W_SEMI);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = round(CARD, CORNER, c);
        bg.setStroke(Math.max(1, dp(c, 1)), LINE);
        b.setBackground(bg);
        b.setMinHeight(dp(c, 46));
        b.setOnClickListener(go);
        return b;
    }

    /** Round button holding a drawn glyph ('<' back arrow or 'o' search). */
    public static View iconButton(Context c, final char glyph, int bg, View.OnClickListener go) {
        View v = new View(c) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas cv) {
                float w = getWidth(), u = w / 44f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.7f * u);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(SUB);
                if (glyph == '<') {
                    Path path = new Path();
                    path.moveTo(25 * u, 14 * u); path.lineTo(17 * u, 22 * u); path.lineTo(25 * u, 30 * u);
                    cv.drawPath(path, p);
                } else {
                    cv.drawCircle(20.5f * u, 20.5f * u, 6.5f * u, p);
                    cv.drawLine(25.5f * u, 25.5f * u, 30 * u, 30 * u, p);
                }
            }
        };
        v.setBackground(round(bg, 22, c));
        v.setOnClickListener(go);
        v.setContentDescription(glyph == '<' ? "Back" : "Search");
        return v;
    }

    // ------------------------------------------------------------ pictures

    /** A picture cropped to fill, with rounded corners (radius in dp; huge = circle). */
    public static ImageView picture(Context c, Bitmap bmp, final float radiusDp, boolean grey) {
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageBitmap(bmp);
        if (radiusDp > 0) clip(iv, radiusDp);
        if (grey) {
            ColorMatrix m = new ColorMatrix();
            m.setSaturation(0);
            iv.setColorFilter(new ColorMatrixColorFilter(m));
            iv.setAlpha(0.65f);
        }
        return iv;
    }

    public static void clip(View v, final float radiusDp) {
        final int r = dp(v.getContext(), Math.min(radiusDp, CORNER));
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        Math.min(r, Math.min(view.getWidth(), view.getHeight()) / 2f));
            }
        });
        v.setClipToOutline(true);
    }

    private static final int[][] TINTS = {
            {BLUE_BG, BLUE}, {GREEN_BG, GREEN}, {VIOLET_BG, VIOLET_TEXT}, {AMBER_BG, AMBER}, {CORAL_BG, CORAL}};

    /**
     * A face: the portrait when there is one, otherwise the person's
     * initial on a tint that is always the same for that name.
     * {@code ring} is a border colour, or 0 for none.
     */
    public static View face(Context c, Bitmap portrait, String name, int sizeDp, int ring, boolean grey) {
        FrameLayout f = new FrameLayout(c);
        int size = dp(c, sizeDp);
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        int inset = ring != 0 ? dp(c, 3) : 0;
        if (ring != 0) {
            f.setBackground(round(ring, CORNER + 2, c));
        }
        View inner = portrait != null ? picture(c, portrait, 999, grey) : initial(c, name, sizeDp * 0.36f, 999);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(size - 2 * inset, size - 2 * inset);
        p.gravity = Gravity.CENTER;
        f.addView(inner, p);
        return f;
    }

    /** What is known about people who have no portrait: name -> {female(1/0), age}. */
    public static final java.util.Map<String, int[]> HINTS = new java.util.HashMap<>();

    /** Stand-in for a missing picture: a simple drawn figure for a person, an initial otherwise. */
    public static View initial(Context c, String name, float sp, float radiusDp) {
        final int[] hint = name == null ? null : HINTS.get(name);
        if (hint != null) {
            final int h = Math.abs(name.hashCode());
            final int[] skins = {0xFFF2D3B8, 0xFFE4B592, 0xFFC98F68, 0xFFA36B49, 0xFF7B4E36};
            final int[] hairs = {0xFF2B2320, 0xFF4A342A, 0xFF7A5236, 0xFFB98A4E, 0xFF1F1B1A};
            final int[] shirts = {0xFFD98E5F, 0xFF8FA66B, 0xFF7FB9B6, 0xFFC9A77E, 0xFFB58FBF};
            final int[] backs = {0xFF9DB7A8, 0xFFD9B79A, 0xFFB7B4D4, 0xFFA9BE9A, 0xFFE0A79A};
            View v = new View(c) {
                final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas cv) {
                    float w = getWidth(), ht = getHeight(), u = Math.min(w, ht) / 100f;
                    float cx = w / 2f, base = ht;
                    boolean female = hint[0] == 1;
                    int age = hint[1];
                    boolean baby = age < 3, child = age < 13;
                    cv.drawColor(backs[h % 5]);
                    float headR = (baby ? 27 : child ? 24 : 21) * u;
                    float headY = base - (baby ? 52 : child ? 56 : 62) * u;
                    int hair = age >= 58 ? 0xFFD8D4CE : hairs[(h / 5) % 5];
                    p.setStyle(Paint.Style.FILL);
                    if (female && !baby) { // long hair behind the shoulders
                        p.setColor(hair);
                        cv.drawRoundRect(new RectF(cx - headR * 1.25f, headY - headR * 0.9f, cx + headR * 1.25f,
                                headY + headR * 1.9f), headR, headR, p);
                    }
                    p.setColor(shirts[(h / 25) % 5]);
                    cv.drawOval(new RectF(cx - 40 * u, base - (baby ? 24 : 30) * u, cx + 40 * u, base + 30 * u), p);
                    p.setColor(skins[(h / 125) % 5]);
                    cv.drawRect(cx - 7 * u, headY + headR * 0.6f, cx + 7 * u, base - 22 * u, p);
                    cv.drawCircle(cx, headY, headR, p);
                    p.setColor(hair);
                    if (baby) {
                        cv.drawArc(new RectF(cx - headR * 0.5f, headY - headR * 1.15f, cx + headR * 0.5f,
                                headY - headR * 0.55f), 180, 180, true, p);
                    } else {
                        cv.drawArc(new RectF(cx - headR * 1.06f, headY - headR * 1.12f, cx + headR * 1.06f,
                                headY + headR * 0.7f), 180, 180, true, p);
                    }
                    p.setColor(0xFF2B2320);
                    cv.drawCircle(cx - headR * 0.36f, headY + headR * 0.12f, 2.2f * u, p);
                    cv.drawCircle(cx + headR * 0.36f, headY + headR * 0.12f, 2.2f * u, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.8f * u);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    cv.drawArc(new RectF(cx - headR * 0.3f, headY + headR * 0.2f, cx + headR * 0.3f,
                            headY + headR * 0.62f), 20, 140, false, p);
                }
            };
            clip(v, radiusDp);
            return v;
        }
        String n = name == null || name.isEmpty() ? "?" : name;
        int[] tint = TINTS[Math.abs(n.hashCode()) % TINTS.length];
        TextView t = text(c, n.substring(0, 1).toUpperCase(), sp, tint[1], W_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(tint[0], 0, c));
        clip(t, radiusDp);
        return t;
    }

    /** A square (or w:h) box that keeps its shape at any width. */
    public static FrameLayout ratioBox(Context c, final float hOverW) {
        return new FrameLayout(c) {
            @Override protected void onMeasure(int wSpec, int hSpec) {
                int w = MeasureSpec.getSize(wSpec);
                super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(Math.round(w * hOverW), MeasureSpec.EXACTLY));
            }
        };
    }

    // --------------------------------------------------------------- rings

    public static final int ICON_NONE = 0, ICON_FIRE = 1, ICON_HOME = 2;

    /** A gauge ring with a number or small drawing in the middle. */
    public static final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float fraction;
        private final int color;
        private final String label;
        private final int icon;
        private final Typeface tf;

        public Ring(Context c, float fraction, int color, String label, int icon) {
            super(c);
            this.fraction = Math.max(0f, Math.min(1f, fraction));
            this.color = color;
            this.label = label;
            this.icon = icon;
            this.tf = face(c, true);
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), u = w / 56f, cx = w / 2f, cy = getHeight() / 2f, r = 22 * u;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6 * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(LINE);
            cv.drawCircle(cx, cy, r, p);
            if (fraction > 0.01f) {
                p.setColor(color);
                cv.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), -90, 360 * fraction, false, p);
            }
            if (icon == ICON_FIRE) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(color);
                Path f = new Path();
                f.moveTo(28 * u, 18 * u);
                f.cubicTo(29 * u, 23 * u, 35 * u, 25 * u, 35 * u, 31 * u);
                f.cubicTo(35 * u, 35 * u, 32 * u, 38 * u, 28 * u, 38 * u);
                f.cubicTo(24 * u, 38 * u, 21 * u, 35 * u, 21 * u, 31 * u);
                f.cubicTo(21 * u, 28 * u, 23 * u, 26 * u, 24 * u, 24 * u);
                f.cubicTo(24 * u, 26 * u, 25 * u, 27 * u, 26 * u, 27 * u);
                f.cubicTo(26 * u, 23 * u, 27 * u, 21 * u, 28 * u, 18 * u);
                f.close();
                cv.drawPath(f, p);
            } else if (icon == ICON_HOME) {
                p.setStrokeWidth(2.5f * u);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(color);
                Path h = new Path();
                h.moveTo(18 * u, 29 * u); h.lineTo(28 * u, 20 * u); h.lineTo(38 * u, 29 * u);
                h.moveTo(21 * u, 27 * u); h.lineTo(21 * u, 36 * u); h.lineTo(35 * u, 36 * u); h.lineTo(35 * u, 27 * u);
                cv.drawPath(h, p);
            } else if (label != null) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(TEXT);
                p.setTypeface(tf);
                p.setFakeBoldText(true);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize((label.length() > 2 ? 12 : 15) * u);
                cv.drawText(label, cx, cy - (p.descent() + p.ascent()) / 2f, p);
                p.setFakeBoldText(false);
            }
        }
    }

    /**
     * One figure in a strip: a quiet name, then the figure in its colour.
     * With no figure the word is the figure ("Steady"); with both, the word
     * sits small beside it ("19 Tight").
     */
    public static LinearLayout gauge(Context c, float fraction, int color, String centre, int icon,
            String name, String word) {
        LinearLayout l = col(c);
        l.setPadding(dp(c, 12), dp(c, 10), dp(c, 6), dp(c, 10));
        l.addView(lines(text(c, name, 13, SUB, W_REGULAR), 1));
        LinearLayout r = row(c);
        r.setGravity(Gravity.BOTTOM);
        String big = centre != null ? centre : word != null ? word : "";
        r.addView(lines(text(c, big, 20, centre != null && word == null ? color : centre != null ? TEXT : color, W_SEMI), 1));
        if (centre != null && word != null) {
            LinearLayout.LayoutParams wp = wrap();
            wp.leftMargin = dp(c, 5);
            wp.bottomMargin = dp(c, 2);
            r.addView(lines(text(c, word, 12, color, W_SEMI), 1), wp);
        }
        LinearLayout.LayoutParams p = wrap();
        p.topMargin = dp(c, 2);
        l.addView(r, p);
        return l;
    }

    /** A hairline, across or down. */
    public static View rule(Context c, boolean down) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        int t = Math.max(1, dp(c, 1));
        v.setLayoutParams(down ? new LinearLayout.LayoutParams(t, ViewGroup.LayoutParams.MATCH_PARENT)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t));
        return v;
    }

    /** A strip of figures side by side with hairlines between them. */
    public static LinearLayout strip(Context c, List<View> cells) {
        LinearLayout card = card(c, CORNER, 0);
        card.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) card.addView(rule(c, true));
            card.addView(cells.get(i), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return card;
    }

    /**
     * One row of a table of people or things: a picture or mark, a name with
     * a quiet line under it, and something on the right. Any part may be null.
     */
    public static LinearLayout tableRow(Context c, View lead, String name, String sub, View right, boolean ruleAbove) {
        LinearLayout wrap = col(c);
        if (ruleAbove) wrap.addView(rule(c, false));
        LinearLayout r = row(c);
        r.setMinimumHeight(dp(c, 54));
        r.setPadding(dp(c, EDGE), dp(c, 7), dp(c, EDGE), dp(c, 7));
        if (lead != null) r.addView(lead);
        LinearLayout mid = col(c);
        mid.addView(lines(text(c, name, 16, TEXT, W_SEMI), 1));
        if (sub != null && !sub.isEmpty()) mid.addView(lines(text(c, sub, 14, SUB, W_REGULAR), 1));
        LinearLayout.LayoutParams mp = weight();
        mp.leftMargin = dp(c, lead != null ? 12 : 0);
        mp.rightMargin = dp(c, 10);
        r.addView(mid, mp);
        if (right != null) r.addView(right);
        wrap.addView(r);
        return wrap;
    }

    public static int level(double v) {
        return v >= 60 ? GREEN : v >= 30 ? AMBER : RED;
    }

    /** A labelled thin bar with its number: "Hope  ▬▬▬▬  72". */
    public static LinearLayout bar(Context c, String label, double value, int color) {
        LinearLayout r = row(c);
        r.setPadding(0, dp(c, 7), 0, dp(c, 7));
        r.addView(lines(text(c, label, 15, SUB, W_REGULAR), 1), lp(dp(c, 104), ViewGroup.LayoutParams.WRAP_CONTENT));
        final float f = (float) Math.max(0, Math.min(1, value / 100.0));
        final int col = color;
        View track = new View(c) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas cv) {
                float h = getHeight(), w = getWidth(), rad = h / 2f;
                p.setColor(LINE);
                cv.drawRoundRect(new RectF(0, 0, w, h), rad, rad, p);
                if (f > 0.01f) {
                    p.setColor(col);
                    cv.drawRoundRect(new RectF(0, 0, Math.max(h, w * f), h), rad, rad, p);
                }
            }
        };
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(c, 6), 1f);
        r.addView(track, tp);
        TextView n = text(c, String.valueOf((int) Math.round(value)), 15, color, W_SEMI);
        n.setGravity(Gravity.END);
        r.addView(n, lp(dp(c, 36), ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    /** Back arrow plus a title, for pages opened from another page. */
    public static LinearLayout backTitle(Context c, String title, View.OnClickListener back) {
        LinearLayout head = row(c);
        head.addView(iconButton(c, '<', CARD, back), lp(dp(c, 44), dp(c, 44)));
        LinearLayout.LayoutParams tp = weight();
        tp.leftMargin = dp(c, 12);
        head.addView(lines(text(c, title, 24, TEXT, W_BOLD), 1), tp);
        return head;
    }

    // ------------------------------------------------------------- tab bar

    public interface TabGo { void go(int index); }

    /** The four tabs along the bottom: a bar of the surface colour, the open tab marked on top. {@code active} is 0..3, or -1 for none. */
    public static LinearLayout tabBar(Context c, int active, final TabGo go) {
        LinearLayout outer = col(c);
        outer.setBackgroundColor(CARD);
        outer.addView(rule(c, false));
        LinearLayout bar = row(c);
        String[] names = {"Today", "People", "Island", "History"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            LinearLayout cell = col(c);
            View mark = new View(c);
            mark.setBackgroundColor(i == active ? GO : 0x00000000);
            LinearLayout.LayoutParams mk = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 3));
            mk.leftMargin = dp(c, 20); mk.rightMargin = dp(c, 20);
            cell.addView(mark, mk);
            TextView t = text(c, names[i], 14, i == active ? TEXT : SUB, i == active ? W_SEMI : W_REGULAR);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(dp(c, 52));
            cell.addView(t, fill());
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { go.go(index); }
            });
            bar.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        outer.addView(bar, fill());
        return outer;
    }
}

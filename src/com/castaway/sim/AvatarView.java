package com.castaway.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * Simple portrait: a colored circle with the person's initials.
 * No photos — the castaways have no portraits on the island.
 */
public class AvatarView extends View {
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String initials = "?";
    private int bgColor = 0xFF0F5E6E;
    private boolean alive = true;

    public AvatarView(Context ctx) { super(ctx); init(); }
    public AvatarView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }

    private void init() {
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    /** Set the person to draw. Color is picked from the shared palette. */
    public void setPerson(String firstName, String lastName, int colorSeed, boolean alive) {
        String f = firstName == null || firstName.isEmpty() ? "?" : firstName.substring(0, 1);
        String l = lastName == null || lastName.isEmpty() ? "" : lastName.substring(0, 1);
        initials = (f + l).toUpperCase(java.util.Locale.US);
        int idx = Math.abs(colorSeed) % WikiUi.AVATAR_COLORS.length;
        bgColor = WikiUi.AVATAR_COLORS[idx];
        this.alive = alive;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - 2;
        circlePaint.setColor(alive ? bgColor : 0xFF6B7280);
        canvas.drawCircle(cx, cy, r, circlePaint);
        textPaint.setTextSize(r * 0.85f);
        float y = cy - (textPaint.descent() + textPaint.ascent()) / 2f;
        canvas.drawText(initials, cx, y, textPaint);
    }
}

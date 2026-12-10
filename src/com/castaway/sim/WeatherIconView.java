package com.castaway.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

/**
 * Small weather icon drawn on a Canvas: sun, moon, cloud, rain, storm.
 * No emoji, no image assets — pure drawing, readable in both themes.
 */
public class WeatherIconView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean storm;
    private double rainMmPerHour;
    private boolean night;

    public WeatherIconView(Context ctx) { super(ctx); }
    public WeatherIconView(Context ctx, AttributeSet attrs) { super(ctx, attrs); }

    public void setWeather(boolean storm, double rainMmPerHour, boolean night) {
        this.storm = storm;
        this.rainMmPerHour = rainMmPerHour;
        this.night = night;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) * 0.30f;

        if (storm) {
            drawCloud(canvas, cx, cy - r * 0.3f, r, 0xFF5A6B7A);
            // Lightning bolt.
            paint.setColor(0xFFFFD23F);
            paint.setStyle(Paint.Style.FILL);
            Path bolt = new Path();
            bolt.moveTo(cx + r * 0.15f, cy + r * 0.1f);
            bolt.lineTo(cx - r * 0.25f, cy + r * 0.9f);
            bolt.lineTo(cx + r * 0.05f, cy + r * 0.9f);
            bolt.lineTo(cx - r * 0.15f, cy + r * 1.5f);
            bolt.lineTo(cx + r * 0.35f, cy + r * 0.55f);
            bolt.lineTo(cx + r * 0.05f, cy + r * 0.55f);
            bolt.close();
            canvas.drawPath(bolt, paint);
            return;
        }
        if (rainMmPerHour > 0.2) {
            drawCloud(canvas, cx, cy - r * 0.4f, r, 0xFF7A8A99);
            paint.setColor(0xFF2B6CB0);
            paint.setStyle(Paint.Style.FILL);
            for (int i = -1; i <= 1; i++) {
                float x = cx + i * r * 0.7f;
                canvas.drawCircle(x, cy + r * 0.9f, r * 0.12f, paint);
                canvas.drawCircle(x, cy + r * 1.25f, r * 0.12f, paint);
            }
            return;
        }
        if (night) {
            // Moon.
            paint.setColor(0xFFF2D8A7);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setColor(0xFFD9BE8C);
            canvas.drawCircle(cx - r * 0.3f, cy - r * 0.2f, r * 0.18f, paint);
            canvas.drawCircle(cx + r * 0.25f, cy + r * 0.3f, r * 0.12f, paint);
            return;
        }
        // Sun.
        paint.setColor(0xFFFFB703);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStrokeWidth(Math.max(2, r * 0.12f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            float x1 = cx + (float) Math.cos(a) * r * 1.3f;
            float y1 = cy + (float) Math.sin(a) * r * 1.3f;
            float x2 = cx + (float) Math.cos(a) * r * 1.65f;
            float y2 = cy + (float) Math.sin(a) * r * 1.65f;
            canvas.drawLine(x1, y1, x2, y2, paint);
        }
    }

    private void drawCloud(Canvas canvas, float cx, float cy, float r, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx - r * 0.55f, cy + r * 0.15f, r * 0.55f, paint);
        canvas.drawCircle(cx, cy - r * 0.25f, r * 0.7f, paint);
        canvas.drawCircle(cx + r * 0.55f, cy + r * 0.15f, r * 0.55f, paint);
        canvas.drawRect(cx - r * 1.05f, cy, cx + r * 1.05f, cy + r * 0.45f, paint);
    }
}

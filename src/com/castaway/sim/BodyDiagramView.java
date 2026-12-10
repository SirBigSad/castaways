package com.castaway.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.castaway.sim.engine.BodyPart;
import com.castaway.sim.engine.Person;

import java.util.ArrayList;
import java.util.List;

/**
 * Tappable front body diagram. Every tracked part group is a region; the
 * fill color is the worst condition in that group (green -> red). Tapping
 * a region reports its parts to the listener, which shows the detail panel
 * below the diagram.
 *
 * <p>Drawn in a fixed virtual space (200 x 330) and scaled to the view.
 * Regions are checked smallest-first so eyes/ears/nose/mouth win over the
 * head circle, and hands/feet win over arms/legs.
 */
public class BodyDiagramView extends View {
    public interface OnPartSelected {
        void onPartSelected(String title, BodyPart[] parts);
    }

    private static final float VW = 200f;
    private static final float VH = 330f;

    private static final class Region {
        final String title;
        final RectF bounds;      // hit rect, virtual coords
        final BodyPart[] parts;
        final int kind;          // 0 circle, 1 rect, 2 round-rect
        final float cx, cy, r;   // circle geometry (kind 0)
        final boolean draw;      // false = hit-test only (small face features)
        Region(String title, RectF bounds, int kind, float cx, float cy, float r, BodyPart... parts) {
            this(title, bounds, kind, cx, cy, r, true, parts);
        }
        Region(String title, RectF bounds, int kind, float cx, float cy, float r,
               boolean draw, BodyPart... parts) {
            this.title = title; this.bounds = bounds; this.kind = kind;
            this.cx = cx; this.cy = cy; this.r = r; this.draw = draw; this.parts = parts;
        }
    }

    private static final List<Region> REGIONS = new ArrayList<>();
    static {
        // Small face features first (hit-test priority). They are not painted
        // as filled shapes — the head circle carries the face color.
        REGIONS.add(new Region("Eyes", new RectF(82, 18, 118, 34), 0, 92, 26, 7, false,
                BodyPart.EYE_LEFT, BodyPart.EYE_RIGHT));
        REGIONS.add(new Region("Nose", new RectF(94, 28, 106, 40), 1, 0, 0, 0, false, BodyPart.NOSE));
        REGIONS.add(new Region("Mouth & teeth", new RectF(88, 38, 112, 50), 1, 0, 0, 0, false,
                BodyPart.MOUTH, BodyPart.TONGUE));
        REGIONS.add(new Region("Ears", new RectF(70, 20, 130, 36), 1, 0, 0, 0, false,
                BodyPart.EAR_LEFT, BodyPart.EAR_RIGHT));
        REGIONS.add(new Region("Head & brain", new RectF(76, 4, 124, 52), 0, 100, 28, 24,
                BodyPart.HEAD, BodyPart.BRAIN));
        REGIONS.add(new Region("Neck", new RectF(90, 52, 110, 64), 1, 0, 0, 0, BodyPart.NECK));
        REGIONS.add(new Region("Chest & heart & lungs", new RectF(68, 64, 132, 120), 1, 0, 0, 0,
                BodyPart.CHEST, BodyPart.HEART, BodyPart.LUNG_LEFT, BodyPart.LUNG_RIGHT));
        REGIONS.add(new Region("Abdomen & organs", new RectF(68, 120, 132, 162), 1, 0, 0, 0,
                BodyPart.ABDOMEN, BodyPart.LIVER, BodyPart.STOMACH, BodyPart.INTESTINES,
                BodyPart.KIDNEYS, BodyPart.BLADDER, BodyPart.SPINE, BodyPart.PELVIS));
        REGIONS.add(new Region("Left arm", new RectF(44, 66, 66, 108), 1, 0, 0, 0,
                BodyPart.UPPER_ARM_LEFT, BodyPart.FOREARM_LEFT));
        REGIONS.add(new Region("Right arm", new RectF(134, 66, 156, 108), 1, 0, 0, 0,
                BodyPart.UPPER_ARM_RIGHT, BodyPart.FOREARM_RIGHT));
        REGIONS.add(new Region("Left hand & fingers", new RectF(40, 108, 66, 152), 1, 0, 0, 0,
                BodyPart.HAND_LEFT, BodyPart.FINGER_L_THUMB, BodyPart.FINGER_L_INDEX,
                BodyPart.FINGER_L_MIDDLE, BodyPart.FINGER_L_RING, BodyPart.FINGER_L_PINKY));
        REGIONS.add(new Region("Right hand & fingers", new RectF(134, 108, 160, 152), 1, 0, 0, 0,
                BodyPart.HAND_RIGHT, BodyPart.FINGER_R_THUMB, BodyPart.FINGER_R_INDEX,
                BodyPart.FINGER_R_MIDDLE, BodyPart.FINGER_R_RING, BodyPart.FINGER_R_PINKY));
        REGIONS.add(new Region("Left leg", new RectF(70, 162, 98, 252), 1, 0, 0, 0,
                BodyPart.THIGH_LEFT, BodyPart.SHIN_LEFT));
        REGIONS.add(new Region("Right leg", new RectF(102, 162, 130, 252), 1, 0, 0, 0,
                BodyPart.THIGH_RIGHT, BodyPart.SHIN_RIGHT));
        REGIONS.add(new Region("Left foot & toes", new RectF(66, 252, 100, 272), 1, 0, 0, 0,
                BodyPart.FOOT_LEFT, BodyPart.TOE_L_BIG, BodyPart.TOE_L_2, BodyPart.TOE_L_3,
                BodyPart.TOE_L_4, BodyPart.TOE_L_5));
        REGIONS.add(new Region("Right foot & toes", new RectF(100, 252, 134, 272), 1, 0, 0, 0,
                BodyPart.FOOT_RIGHT, BodyPart.TOE_R_BIG, BodyPart.TOE_R_2, BodyPart.TOE_R_3,
                BodyPart.TOE_R_4, BodyPart.TOE_R_5));
        REGIONS.add(new Region("Skin (whole body)", new RectF(60, 280, 140, 300), 1, 0, 0, 0,
                BodyPart.SKIN));
    }

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Person person;
    private int selected = -1;
    private OnPartSelected listener;

    public BodyDiagramView(Context ctx) { super(ctx); init(); }
    public BodyDiagramView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(2);
        textPaint.setTextSize(10);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** Set the person whose body is drawn (call under SimStore.LOCK). */
    public void setPerson(Person person) {
        this.person = person;
        invalidate();
    }

    public void setOnPartSelected(OnPartSelected listener) { this.listener = listener; }

    public void selectRegion(int index) {
        selected = index;
        invalidate();
        if (listener != null && index >= 0 && index < REGIONS.size()) {
            Region r = REGIONS.get(index);
            listener.onPartSelected(r.title, r.parts);
        }
    }

    private double worstIn(Region r) {
        if (person == null) return 100;
        double worst = 100;
        for (BodyPart p : r.parts) {
            double c = person.body.partCondition(p);
            if (c < worst) worst = c;
        }
        return worst;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / VW, getHeight() / VH);
        float ox = (getWidth() - VW * scale) / 2f;
        float oy = (getHeight() - VH * scale) / 2f;
        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);

        int textColor = WikiUi.textPrimary(getContext());
        int secondary = WikiUi.textSecondary(getContext());
        strokePaint.setColor(textColor);

        // Draw big regions first (head, torso, limbs), small features on top.
        for (int i = REGIONS.size() - 1; i >= 0; i--) {
            Region r = REGIONS.get(i);
            if (!r.draw) continue;
            double worst = worstIn(r);
            fillPaint.setColor(WikiUi.healthColor(worst));
            fillPaint.setAlpha(200);
            fillPaint.setStyle(Paint.Style.FILL);
            if (r.kind == 0) {
                canvas.drawCircle(r.cx, r.cy, r.r, fillPaint);
                canvas.drawCircle(r.cx, r.cy, r.r, strokePaint);
            } else {
                canvas.drawRoundRect(r.bounds, 6, 6, fillPaint);
                canvas.drawRoundRect(r.bounds, 6, 6, strokePaint);
            }
            if (i == selected) {
                strokePaint.setColor(WikiUi.coral(getContext()));
                strokePaint.setStrokeWidth(4);
                if (r.kind == 0) canvas.drawCircle(r.cx, r.cy, r.r + 2, strokePaint);
                else canvas.drawRoundRect(r.bounds, 6, 6, strokePaint);
                strokePaint.setColor(textColor);
                strokePaint.setStrokeWidth(2);
            }
        }

        // Selected region highlight for hit-test-only face regions.
        if (selected >= 0 && selected < REGIONS.size() && !REGIONS.get(selected).draw) {
            Region r = REGIONS.get(selected);
            strokePaint.setColor(WikiUi.coral(getContext()));
            strokePaint.setStrokeWidth(4);
            canvas.drawRoundRect(r.bounds, 6, 6, strokePaint);
            strokePaint.setColor(textColor);
            strokePaint.setStrokeWidth(2);
        }

        // Face: eyes and mouth line, drawn over the head.
        fillPaint.setColor(Color.WHITE);
        fillPaint.setAlpha(255);
        canvas.drawCircle(92, 26, 3, fillPaint);
        canvas.drawCircle(108, 26, 3, fillPaint);
        fillPaint.setColor(textColor);
        canvas.drawCircle(92, 26, 1.5f, fillPaint);
        canvas.drawCircle(108, 26, 1.5f, fillPaint);
        strokePaint.setStrokeWidth(2);
        canvas.drawLine(94, 44, 106, 44, strokePaint);

        // Labels for the big groups. "head" sits to the right of the head
        // circle (not on the neck, where it collided with the mouth
        // highlight); the skin hint sits below the skin bar, not on it.
        textPaint.setColor(secondary);
        canvas.drawText("head", 146, 32, textPaint);
        canvas.drawText("chest", 100, 96, textPaint);
        canvas.drawText("abdomen", 100, 145, textPaint);
        canvas.drawText("arm", 55, 90, textPaint);
        canvas.drawText("arm", 145, 90, textPaint);
        canvas.drawText("hand", 53, 130, textPaint);
        canvas.drawText("hand", 147, 130, textPaint);
        canvas.drawText("leg", 84, 210, textPaint);
        canvas.drawText("leg", 116, 210, textPaint);
        canvas.drawText("foot", 83, 267, textPaint);
        canvas.drawText("foot", 117, 267, textPaint);
        canvas.drawText("skin — tap for whole-body skin", 100, 314, textPaint);

        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP) return true;
        float scale = Math.min(getWidth() / VW, getHeight() / VH);
        float ox = (getWidth() - VW * scale) / 2f;
        float oy = (getHeight() - VH * scale) / 2f;
        float vx = (event.getX() - ox) / scale;
        float vy = (event.getY() - oy) / scale;
        // Smallest-first order: REGIONS is already ordered that way.
        for (int i = 0; i < REGIONS.size(); i++) {
            Region r = REGIONS.get(i);
            if (r.kind == 0) {
                if (Math.hypot(vx - r.cx, vy - r.cy) <= r.r) { selectRegion(i); return true; }
            } else if (r.bounds.contains(vx, vy)) {
                selectRegion(i);
                return true;
            }
        }
        return true;
    }
}
